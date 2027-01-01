package org.matrix.rustsdk

import android.content.Context

/**
 * Gives matrix-rust-sdk the app's Android [Context]. Its HTTPS certificate checks (rustls-platform-verifier) use
 * Android's trusted certificates through [org.rustls.platformverifier.CertificateVerifier], and fail with
 * "Expect rustls-platform-verifier to be initialized" until this has run.
 *
 * The package and names must stay exactly as they are: the native library exports
 * `Java_org_matrix_rustsdk_Android_init`. Call [init] once, before any network use (PeerChatApp.onCreate).
 */
object Android {
    init {
        System.loadLibrary("matrix_sdk_ffi")
    }

    @JvmStatic
    external fun init(context: Context)
}
