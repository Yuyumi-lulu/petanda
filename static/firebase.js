import { initializeApp } from 'https://www.gstatic.com/firebasejs/11.6.0/firebase-app.js';
import {
  getAuth,
  GoogleAuthProvider,
  signInWithPopup,
  signOut,
  onAuthStateChanged,
} from 'https://www.gstatic.com/firebasejs/11.6.0/firebase-auth.js';
import {
  getFirestore,
  initializeFirestore,
  persistentLocalCache,
  persistentMultipleTabManager,
  doc,
  getDoc,
  setDoc,
  updateDoc,
  deleteDoc,
  collection,
  query,
  where,
  getDocs,
  onSnapshot,
  writeBatch,
} from 'https://www.gstatic.com/firebasejs/11.6.0/firebase-firestore.js';

export const OperationType = Object.freeze({
  CREATE: 'create',
  UPDATE: 'update',
  DELETE: 'delete',
  LIST: 'list',
  GET: 'get',
  WRITE: 'write',
});

let cachedServices = null;

export async function initFirebase() {
  if (cachedServices) return cachedServices;

  const res = await fetch('/api/firebase-config');
  if (!res.ok) {
    throw new Error('Cloud sync configuration is unavailable right now.');
  }
  const firebaseConfig = await res.json();
  const app = initializeApp(firebaseConfig);
  const auth = getAuth(app);

  let db;
  try {
    db = initializeFirestore(
      app,
      { localCache: persistentLocalCache({ tabManager: persistentMultipleTabManager() }) },
      firebaseConfig.firestoreDatabaseId
    );
  } catch {
    db = getFirestore(app, firebaseConfig.firestoreDatabaseId);
  }

  cachedServices = { app, auth, db, config: firebaseConfig };
  return cachedServices;
}

export function handleFirestoreError(error, operationType, path) {
  const auth = cachedServices?.auth;
  const u = auth?.currentUser || null;
  const errInfo = {
    error: error instanceof Error ? error.message : String(error),
    operationType,
    path: path ?? null,
    authInfo: {
      userId: u?.uid ?? null,
      email: u?.email ?? null,
      emailVerified: u?.emailVerified ?? null,
      isAnonymous: u?.isAnonymous ?? null,
      tenantId: u?.tenantId ?? null,
      providerInfo: (u?.providerData || []).map((p) => ({
        providerId: p.providerId,
        email: p.email,
      })),
    },
  };
  console.error('Firestore Error: ', JSON.stringify(errInfo));
  throw new Error(JSON.stringify(errInfo));
}

export function getStandaloneUrl() {
  const url = new URL(window.location.href);
  if (url.hostname === '127.0.0.1') {
    url.hostname = 'localhost';
  }
  return url;
}

export function normalizeLocalhostIfNeeded() {
  const url = new URL(window.location.href);
  if (url.hostname === '127.0.0.1') {
    url.hostname = 'localhost';
    window.location.replace(url.toString());
    return true;
  }
  return false;
}

export function isEmbeddedPreview() {
  try {
    return window.self !== window.top;
  } catch {
    return true;
  }
}

export function showSignInFallbackBanner(message) {
  let banner = document.getElementById('authFallbackBanner');
  const standaloneUrl = getStandaloneUrl().toString();
  if (!banner) {
    banner = document.createElement('div');
    banner.id = 'authFallbackBanner';
    banner.className = 'auth-fallback-banner';
    banner.setAttribute('role', 'alert');
    document.body.prepend(banner);
  }
  banner.innerHTML = '';
  const text = document.createElement('span');
  text.textContent = message || 'Sign-in popup could not complete inside this view. ';
  const link = document.createElement('a');
  link.href = standaloneUrl;
  link.target = '_blank';
  link.rel = 'noopener noreferrer';
  link.className = 'auth-fallback-link';
  link.textContent = 'Open in Browser to Sign In';
  const close = document.createElement('button');
  close.type = 'button';
  close.className = 'icon-btn-sm';
  close.textContent = '×';
  close.setAttribute('aria-label', 'Dismiss notice');
  close.addEventListener('click', () => banner.remove());
  banner.append(text, link, close);
}

export async function signInWithGoogle() {
  if (normalizeLocalhostIfNeeded()) return null;
  const { auth } = await initFirebase();

  if (isEmbeddedPreview()) {
    showSignInFallbackBanner('Embedded previews can block Google Sign-In popups. ');
  }

  try {
    const provider = new GoogleAuthProvider();
    const cred = await signInWithPopup(auth, provider);
    const banner = document.getElementById('authFallbackBanner');
    if (banner) banner.remove();
    return cred.user;
  } catch (err) {
    const code = err?.code || '';
    if (
      code === 'auth/popup-blocked' ||
      code === 'auth/popup-closed-by-user' ||
      code === 'auth/cancelled-popup-request' ||
      code === 'auth/unauthorized-domain'
    ) {
      const msg =
        code === 'auth/unauthorized-domain'
          ? 'This domain is still activating for Google Sign-In (wait a moment and reload), or '
          : 'Google Sign-In popup was blocked or closed. ';
      showSignInFallbackBanner(msg);
      return null;
    }
    throw err;
  }
}

export async function signOutUser() {
  const { auth } = await initFirebase();
  await signOut(auth);
}

export {
  onAuthStateChanged,
  doc,
  getDoc,
  setDoc,
  updateDoc,
  deleteDoc,
  collection,
  query,
  where,
  getDocs,
  onSnapshot,
  writeBatch,
};
