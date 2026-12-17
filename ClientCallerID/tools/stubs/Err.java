package com.clientcaller.app;

/** Test-only stand-in for the app's swallowed-error recorder (no Android). */
final class Err {
    private Err() { }
    static void log(Throwable e) { }
}
