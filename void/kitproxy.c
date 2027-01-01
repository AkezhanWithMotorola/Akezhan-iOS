// Tells WebKit which way it has to take into the network. The Android side of WPE 0.3 has no method for it, the library underneath has.
// Nothing is linked against WebKit: its functions are asked for by name, and when they are not there, nothing happens.
#include <dlfcn.h>
#include <jni.h>
#include <stddef.h>

typedef void *(*New)(const char *, const char *const *);
typedef void (*Set)(void *, int, void *);
typedef void (*Free)(void *);

JNIEXPORT jboolean JNICALL Java_com_lormusic_app_browser_KitProxy_set(JNIEnv *env, jclass c, jlong session, jstring url) {
    (void)c;
    void *lib = dlopen("libWPEWebKit-2.0.so", RTLD_NOW | RTLD_NOLOAD);
    if (!lib || !session) return JNI_FALSE;
    New make = (New)dlsym(lib, "webkit_network_proxy_settings_new");
    Set set = (Set)dlsym(lib, "webkit_network_session_set_proxy_settings");
    Free drop = (Free)dlsym(lib, "webkit_network_proxy_settings_free");
    if (!make || !set || !drop) return JNI_FALSE;
    // What Java holds is the WKNetworkSession of wpe-android 0.3.3: a shared_ptr of two words, and behind it the session of WebKit.
    void *s = ((void **)(size_t)session)[2];
    if (!s) return JNI_FALSE;
    if (!url) { set(s, 0, NULL); return JNI_TRUE; } // WEBKIT_NETWORK_PROXY_MODE_DEFAULT
    const char *u = (*env)->GetStringUTFChars(env, url, NULL);
    static const char *const around[] = {"127.0.0.1", "localhost", "::1", NULL};
    void *way = make(u, around);
    set(s, 2, way); // WEBKIT_NETWORK_PROXY_MODE_CUSTOM
    drop(way);
    (*env)->ReleaseStringUTFChars(env, url, u);
    return JNI_TRUE;
}
