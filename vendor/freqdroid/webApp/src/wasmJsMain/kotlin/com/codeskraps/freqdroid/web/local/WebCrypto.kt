@file:OptIn(ExperimentalWasmJsInterop::class)

package com.codeskraps.freqdroid.web.local

import kotlin.js.ExperimentalWasmJsInterop
import kotlin.js.JsAny
import kotlin.js.JsString
import kotlin.js.Promise

/*
 * WebCrypto and IndexedDB for the web app's secrets (WebSecretStore).
 *
 * One AES-GCM 256 key per browser profile and site, made with `extractable: false` and kept in
 * IndexedDB ("freqdroid" → "keys" → "secrets"). The browser can use it but never hands its bytes
 * to a script, so a copy of localStorage alone can't be decrypted. A script running on the page
 * can still ask the browser to decrypt, as it can with any web app's stored login.
 */

/**
 * The key, made on first use. `add` (not `put`) so two tabs opening at once can't replace each
 * other's key: the one that loses reads back the winner's.
 */
internal fun secretsKey(): Promise<JsAny> = js(
    """(async () => {
        const open = () => new Promise((res, rej) => {
            const r = indexedDB.open('freqdroid', 1);
            r.onupgradeneeded = () => r.result.createObjectStore('keys');
            r.onsuccess = () => res(r.result);
            r.onerror = () => rej(r.error);
        });
        const db = await open();
        const get = () => new Promise((res, rej) => {
            const r = db.transaction('keys').objectStore('keys').get('secrets');
            r.onsuccess = () => res(r.result);
            r.onerror = () => rej(r.error);
        });
        let key = await get();
        if (!key) {
            const made = await crypto.subtle.generateKey({ name: 'AES-GCM', length: 256 }, false, ['encrypt', 'decrypt']);
            const added = await new Promise((res) => {
                const t = db.transaction('keys', 'readwrite');
                t.objectStore('keys').add(made, 'secrets');
                t.oncomplete = () => res(true);
                t.onerror = (e) => { e.preventDefault(); res(false); };
                t.onabort = () => res(false);
            });
            key = added ? made : await get();
        }
        db.close();
        if (!key) throw new Error('No secrets key');
        return key;
    })()"""
)

/**
 * [plain] encrypted with [key], as base64 of the 12-byte IV and the ciphertext. [name] (the
 * secret's storage key) is the additional data, so a ciphertext copied under another name
 * doesn't decrypt.
 */
internal fun encryptSecret(key: JsAny, name: String, plain: String): Promise<JsString> = js(
    """(async () => {
        const enc = new TextEncoder();
        const iv = crypto.getRandomValues(new Uint8Array(12));
        const ct = new Uint8Array(await crypto.subtle.encrypt(
            { name: 'AES-GCM', iv: iv, additionalData: enc.encode(name) }, key, enc.encode(plain)));
        const all = new Uint8Array(iv.length + ct.length);
        all.set(iv);
        all.set(ct, iv.length);
        let s = '';
        for (let i = 0; i < all.length; i++) s += String.fromCharCode(all[i]);
        return btoa(s);
    })()"""
)

/** [encryptSecret] undone, or null when it doesn't decrypt (another key, another name, damaged). */
internal fun decryptSecret(key: JsAny, name: String, sealed: String): Promise<JsString?> = js(
    """(async () => {
        try {
            const bin = atob(sealed);
            const all = new Uint8Array(bin.length);
            for (let i = 0; i < bin.length; i++) all[i] = bin.charCodeAt(i);
            const plain = await crypto.subtle.decrypt(
                { name: 'AES-GCM', iv: all.slice(0, 12), additionalData: new TextEncoder().encode(name) },
                key, all.slice(12));
            return new TextDecoder().decode(plain);
        } catch (e) {
            return null;
        }
    })()"""
)
