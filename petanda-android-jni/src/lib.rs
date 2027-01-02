use jni::objects::{JClass, JString};
use jni::sys::{jint, jstring};
use jni::JNIEnv;
use petanda::export::{render_ics, render_standalone_html};
use petanda::models::{ExportIcsRequest, ExportSiteRequest, GenerateRequest, NormalizedSlot};
use petanda::schedule::{
    detect_conflicts, find_now_and_next, generate_timetables, merge_uitm_slots, ScheduleSlot,
};
use petanda::uitm::UitmClient;
use serde::Serialize;
use serde_json::json;
use std::panic::{catch_unwind, AssertUnwindSafe};
use std::sync::OnceLock;
use tokio::runtime::Runtime;

fn runtime() -> &'static Runtime {
    static RT: OnceLock<Runtime> = OnceLock::new();
    RT.get_or_init(|| {
        tokio::runtime::Builder::new_multi_thread()
            .worker_threads(2)
            .enable_all()
            .build()
            .expect("failed to build Tokio runtime")
    })
}

fn client() -> &'static UitmClient {
    static CLIENT: OnceLock<UitmClient> = OnceLock::new();
    CLIENT.get_or_init(UitmClient::new)
}

fn ok_json<T: Serialize>(data: &T) -> String {
    json!({ "ok": true, "data": data }).to_string()
}

fn err_json(msg: impl Into<String>) -> String {
    json!({ "ok": false, "error": msg.into() }).to_string()
}

fn get_string(env: &mut JNIEnv, s: &JString) -> Result<String, String> {
    env.get_string(s)
        .map(|js| js.into())
        .map_err(|e| format!("Invalid string argument: {e}"))
}

fn wrap_jni<F>(env: &mut JNIEnv, f: F) -> jstring
where
    F: FnOnce(&mut JNIEnv) -> Result<String, String>,
{
    let result = catch_unwind(AssertUnwindSafe(|| f(env)));
    let out = match result {
        Ok(Ok(json)) => json,
        Ok(Err(e)) => err_json(e),
        Err(_) => err_json("Unexpected native engine error"),
    };
    env.new_string(out)
        .map(|s| s.into_raw())
        .unwrap_or(std::ptr::null_mut())
}

#[no_mangle]
pub extern "system" fn Java_com_petanda_app_rust_PetandaNative_nativeUitmHealth(
    mut env: JNIEnv,
    _class: JClass,
) -> jstring {
    wrap_jni(&mut env, |_| {
        let res = runtime().block_on(client().health());
        Ok(ok_json(&res))
    })
}

#[no_mangle]
pub extern "system" fn Java_com_petanda_app_rust_PetandaNative_nativeUitmCampuses(
    mut env: JNIEnv,
    _class: JClass,
) -> jstring {
    wrap_jni(&mut env, |_| {
        let res = runtime().block_on(client().get_campuses());
        Ok(ok_json(&res))
    })
}

#[no_mangle]
pub extern "system" fn Java_com_petanda_app_rust_PetandaNative_nativeUitmFaculties(
    mut env: JNIEnv,
    _class: JClass,
) -> jstring {
    wrap_jni(&mut env, |_| {
        let res = runtime().block_on(client().get_faculties());
        Ok(ok_json(&res))
    })
}

#[no_mangle]
pub extern "system" fn Java_com_petanda_app_rust_PetandaNative_nativeUitmSubjects(
    mut env: JNIEnv,
    _class: JClass,
    campus: JString,
    faculty: JString,
    course: JString,
) -> jstring {
    wrap_jni(&mut env, |e| {
        let c = get_string(e, &campus)?;
        let f = get_string(e, &faculty)?;
        let q = get_string(e, &course)?;
        let items = runtime().block_on(client().get_subjects(&c, &f, &q))?;
        Ok(ok_json(&items))
    })
}

#[no_mangle]
pub extern "system" fn Java_com_petanda_app_rust_PetandaNative_nativeUitmGroups(
    mut env: JNIEnv,
    _class: JClass,
    path: JString,
    subject: JString,
) -> jstring {
    wrap_jni(&mut env, |e| {
        let p = get_string(e, &path)?;
        let s = get_string(e, &subject)?;
        let items = runtime().block_on(client().get_groups(&p, &s))?;
        Ok(ok_json(&items))
    })
}

#[no_mangle]
pub extern "system" fn Java_com_petanda_app_rust_PetandaNative_nativeUitmMatric(
    mut env: JNIEnv,
    _class: JClass,
    matric_no: JString,
) -> jstring {
    wrap_jni(&mut env, |e| {
        let m = get_string(e, &matric_no)?;
        let items = runtime().block_on(client().fetch_by_matric(&m))?;
        Ok(ok_json(&items))
    })
}

#[no_mangle]
pub extern "system" fn Java_com_petanda_app_rust_PetandaNative_nativeDetectConflicts(
    mut env: JNIEnv,
    _class: JClass,
    slots_json: JString,
) -> jstring {
    wrap_jni(&mut env, |e| {
        let raw = get_string(e, &slots_json)?;
        let slots: Vec<ScheduleSlot> =
            serde_json::from_str(&raw).map_err(|err| format!("Bad slots JSON: {err}"))?;
        let report = detect_conflicts(&slots);
        Ok(ok_json(&report))
    })
}

#[no_mangle]
pub extern "system" fn Java_com_petanda_app_rust_PetandaNative_nativeFindNowAndNext(
    mut env: JNIEnv,
    _class: JClass,
    slots_json: JString,
    day: jint,
    minute_of_day: jint,
    parity: JString,
    date_str: JString,
) -> jstring {
    wrap_jni(&mut env, |e| {
        let raw = get_string(e, &slots_json)?;
        let p = get_string(e, &parity)?;
        let d = get_string(e, &date_str)?;
        let slots: Vec<ScheduleSlot> =
            serde_json::from_str(&raw).map_err(|err| format!("Bad slots JSON: {err}"))?;
        let res = find_now_and_next(
            &slots,
            day.clamp(0, 6) as u8,
            minute_of_day.clamp(0, 1440) as u16,
            &p,
            &d,
        );
        Ok(ok_json(&res))
    })
}

#[no_mangle]
pub extern "system" fn Java_com_petanda_app_rust_PetandaNative_nativeMergeUitm(
    mut env: JNIEnv,
    _class: JClass,
    existing_json: JString,
    incoming_json: JString,
    source_key: JString,
    source_ref: JString,
) -> jstring {
    wrap_jni(&mut env, |e| {
        let ex_raw = get_string(e, &existing_json)?;
        let inc_raw = get_string(e, &incoming_json)?;
        let sk = get_string(e, &source_key)?;
        let sr = get_string(e, &source_ref)?;
        let existing: Vec<ScheduleSlot> =
            serde_json::from_str(&ex_raw).map_err(|err| format!("Bad existing JSON: {err}"))?;
        let incoming: Vec<NormalizedSlot> =
            serde_json::from_str(&inc_raw).map_err(|err| format!("Bad incoming JSON: {err}"))?;
        let plan = merge_uitm_slots(&existing, &incoming, &sk, &sr);
        Ok(ok_json(&plan))
    })
}

#[no_mangle]
pub extern "system" fn Java_com_petanda_app_rust_PetandaNative_nativeGenerateTimetables(
    mut env: JNIEnv,
    _class: JClass,
    req_json: JString,
) -> jstring {
    wrap_jni(&mut env, |e| {
        let raw = get_string(e, &req_json)?;
        let req: GenerateRequest =
            serde_json::from_str(&raw).map_err(|err| format!("Bad generate JSON: {err}"))?;
        let options = generate_timetables(&req);
        Ok(ok_json(&options))
    })
}

#[no_mangle]
pub extern "system" fn Java_com_petanda_app_rust_PetandaNative_nativeExportHtml(
    mut env: JNIEnv,
    _class: JClass,
    req_json: JString,
) -> jstring {
    wrap_jni(&mut env, |e| {
        let raw = get_string(e, &req_json)?;
        let req: ExportSiteRequest =
            serde_json::from_str(&raw).map_err(|err| format!("Bad export HTML JSON: {err}"))?;
        let html = render_standalone_html(&req);
        Ok(ok_json(&html))
    })
}

#[no_mangle]
pub extern "system" fn Java_com_petanda_app_rust_PetandaNative_nativeExportIcs(
    mut env: JNIEnv,
    _class: JClass,
    req_json: JString,
) -> jstring {
    wrap_jni(&mut env, |e| {
        let raw = get_string(e, &req_json)?;
        let req: ExportIcsRequest =
            serde_json::from_str(&raw).map_err(|err| format!("Bad export ICS JSON: {err}"))?;
        let ics = render_ics(&req);
        Ok(ok_json(&ics))
    })
}
