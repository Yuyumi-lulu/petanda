use axum::{
    extract::{Query, State},
    http::{header, HeaderValue, StatusCode},
    response::{Html, IntoResponse, Response},
    routing::{get, post},
    Json, Router,
};
use petanda::{
    export,
    models::{
        ExportIcsRequest, ExportSiteRequest, GenerateRequest, GroupsQuery, MatricRequest,
        SubjectsQuery,
    },
    schedule,
    uitm::UitmClient,
};
use serde_json::json;
use std::env;
use std::net::SocketAddr;
use std::path::Path;
use tokio::fs;
use tower_http::{compression::CompressionLayer, services::ServeDir, trace::TraceLayer};

#[derive(Clone)]
struct AppState {
    uitm: UitmClient,
}

#[tokio::main]
async fn main() {
    tracing_subscriber::fmt()
        .with_env_filter(
            tracing_subscriber::EnvFilter::try_from_default_env()
                .unwrap_or_else(|_| "petanda=info,tower_http=info".into()),
        )
        .init();

    let state = AppState {
        uitm: UitmClient::new(),
    };

    let app = Router::new()
        .route("/", get(serve_index))
        .route("/site/{slug}", get(serve_site))
        .route("/sw.js", get(serve_sw))
        .route("/manifest.webmanifest", get(serve_manifest))
        .route("/icon.svg", get(serve_icon))
        .route("/download/petanda.apk", get(serve_apk))
        .route("/healthz", get(api_health))
        .route("/api/health", get(api_health))
        .route("/api/firebase-config", get(firebase_config))
        .route("/api/uitm/health", get(uitm_health))
        .route("/api/uitm/campuses", get(uitm_campuses))
        .route("/api/uitm/faculties", get(uitm_faculties))
        .route("/api/uitm/subjects", get(uitm_subjects))
        .route("/api/uitm/groups", get(uitm_groups))
        .route("/api/uitm/matric", post(uitm_matric))
        .route("/api/uitm/generate", post(uitm_generate))
        .route("/api/export/html", post(export_html))
        .route("/api/export/ics", post(export_ics))
        .nest_service("/static", ServeDir::new("static"))
        .layer(CompressionLayer::new())
        .layer(TraceLayer::new_for_http())
        .with_state(state);

    let port: u16 = env::var("PORT")
        .ok()
        .and_then(|v| v.parse().ok())
        .unwrap_or(8080);
    let host = if env::var("K_SERVICE").is_ok() {
        [0, 0, 0, 0]
    } else {
        [127, 0, 0, 1]
    };
    let addr = SocketAddr::from((host, port));

    println!("Petanda listening at http://localhost:{}", port);

    let listener = tokio::net::TcpListener::bind(addr)
        .await
        .expect("failed to bind TCP listener");
    axum::serve(listener, app)
        .with_graceful_shutdown(shutdown_signal())
        .await
        .expect("server error");
}

async fn shutdown_signal() {
    let _ = tokio::signal::ctrl_c().await;
}

async fn read_static_file(
    path: &str,
    content_type: &'static str,
    extra_headers: &[(&'static str, &'static str)],
) -> Response {
    match fs::read(Path::new(path)).await {
        Ok(bytes) => {
            let mut resp = (StatusCode::OK, bytes).into_response();
            resp.headers_mut()
                .insert(header::CONTENT_TYPE, HeaderValue::from_static(content_type));
            for (k, v) in extra_headers {
                if let Ok(name) = header::HeaderName::from_bytes(k.as_bytes()) {
                    resp.headers_mut().insert(name, HeaderValue::from_static(v));
                }
            }
            resp
        }
        Err(_) => (StatusCode::NOT_FOUND, "Not found").into_response(),
    }
}

async fn serve_index() -> Response {
    read_static_file(
        "static/index.html",
        "text/html; charset=utf-8",
        &[("Cache-Control", "no-cache")],
    )
    .await
}

async fn serve_site() -> Response {
    read_static_file(
        "static/site.html",
        "text/html; charset=utf-8",
        &[("Cache-Control", "no-cache")],
    )
    .await
}

async fn serve_sw() -> Response {
    read_static_file(
        "static/sw.js",
        "application/javascript; charset=utf-8",
        &[
            ("Service-Worker-Allowed", "/"),
            ("Cache-Control", "no-cache"),
        ],
    )
    .await
}

async fn serve_manifest() -> Response {
    read_static_file(
        "static/manifest.webmanifest",
        "application/manifest+json; charset=utf-8",
        &[("Cache-Control", "public, max-age=3600")],
    )
    .await
}

async fn serve_icon() -> Response {
    read_static_file(
        "static/icon.svg",
        "image/svg+xml",
        &[("Cache-Control", "public, max-age=86400")],
    )
    .await
}

async fn serve_apk() -> Response {
    read_static_file(
        "static/downloads/petanda.apk",
        "application/vnd.android.package-archive",
        &[
            ("Content-Disposition", "attachment; filename=\"petanda.apk\""),
            ("Cache-Control", "public, max-age=300"),
        ],
    )
    .await
}

async fn api_health() -> impl IntoResponse {
    Json(json!({ "ok": true, "app": "Petanda", "version": "1.1.0" }))
}

async fn firebase_config() -> Response {
    match fs::read_to_string("firebase-applet-config.json").await {
        Ok(content) => {
            let mut resp = (StatusCode::OK, content).into_response();
            resp.headers_mut().insert(
                header::CONTENT_TYPE,
                HeaderValue::from_static("application/json; charset=utf-8"),
            );
            resp.headers_mut()
                .insert(header::CACHE_CONTROL, HeaderValue::from_static("public, max-age=300"));
            resp
        }
        Err(_) => (
            StatusCode::SERVICE_UNAVAILABLE,
            Json(json!({ "error": "Cloud sync configuration not available." })),
        )
            .into_response(),
    }
}

async fn uitm_health(State(state): State<AppState>) -> impl IntoResponse {
    Json(state.uitm.health().await)
}

async fn uitm_campuses(State(state): State<AppState>) -> impl IntoResponse {
    Json(state.uitm.get_campuses().await)
}

async fn uitm_faculties(State(state): State<AppState>) -> impl IntoResponse {
    Json(state.uitm.get_faculties().await)
}

async fn uitm_subjects(
    State(state): State<AppState>,
    Query(q): Query<SubjectsQuery>,
) -> Response {
    match state
        .uitm
        .get_subjects(&q.campus, &q.faculty, &q.course)
        .await
    {
        Ok(items) => Json(json!({ "items": items })).into_response(),
        Err(msg) => (StatusCode::BAD_GATEWAY, Json(json!({ "error": msg }))).into_response(),
    }
}

async fn uitm_groups(
    State(state): State<AppState>,
    Query(q): Query<GroupsQuery>,
) -> Response {
    match state.uitm.get_groups(&q.path, &q.subject).await {
        Ok(items) => Json(json!({ "items": items })).into_response(),
        Err(msg) => (StatusCode::BAD_REQUEST, Json(json!({ "error": msg }))).into_response(),
    }
}

async fn uitm_matric(
    State(state): State<AppState>,
    Json(req): Json<MatricRequest>,
) -> Response {
    match state.uitm.fetch_by_matric(&req.matric_no).await {
        Ok(items) => Json(json!({ "items": items })).into_response(),
        Err(msg) => (StatusCode::BAD_REQUEST, Json(json!({ "error": msg }))).into_response(),
    }
}

async fn uitm_generate(Json(req): Json<GenerateRequest>) -> Response {
    let options = schedule::generate_timetables(&req);
    Json(json!({
        "count": options.len(),
        "options": options
    }))
    .into_response()
}

async fn export_html(Json(req): Json<ExportSiteRequest>) -> Response {
    let html = export::render_standalone_html(&req);
    let mut resp = Html(html).into_response();
    resp.headers_mut().insert(
        header::CONTENT_DISPOSITION,
        HeaderValue::from_static("attachment; filename=\"petanda-timetable.html\""),
    );
    resp
}

async fn export_ics(Json(req): Json<ExportIcsRequest>) -> Response {
    let ics = export::render_ics(&req);
    let mut resp = (StatusCode::OK, ics).into_response();
    resp.headers_mut().insert(
        header::CONTENT_TYPE,
        HeaderValue::from_static("text/calendar; charset=utf-8"),
    );
    resp.headers_mut().insert(
        header::CONTENT_DISPOSITION,
        HeaderValue::from_static("attachment; filename=\"petanda-timetable.ics\""),
    );
    resp
}
