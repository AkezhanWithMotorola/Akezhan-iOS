// Tells WebKit which way it has to take into the network. The Android side of WPE 0.3 has no method for it, the library underneath has.
// Nothing is linked against WebKit: its functions are asked for by name, and when they are not there, nothing happens.
#include <android/sync.h>
#include <dlfcn.h>
#include <jni.h>
#include <link.h>
#include <poll.h>
#include <stddef.h>
#include <string.h>
#include <sys/mman.h>
#include <unistd.h>

typedef void *(*New)(const char *, const char *const *);
typedef void *(*Session)(void);
typedef void (*Set)(void *, int, void *);
typedef void (*Free)(void *);

JNIEXPORT jboolean JNICALL Java_com_lormusic_app_browser_KitProxy_set(JNIEnv *env, jclass c, jstring url) {
    (void)c;
    void *lib = dlopen("libWPEWebKit-2.0.so", RTLD_NOW | RTLD_NOLOAD);
    if (!lib) return JNI_FALSE;
    Session own = (Session)dlsym(lib, "webkit_network_session_get_default");
    New make = (New)dlsym(lib, "webkit_network_proxy_settings_new");
    Set set = (Set)dlsym(lib, "webkit_network_session_set_proxy_settings");
    Free drop = (Free)dlsym(lib, "webkit_network_proxy_settings_free");
    if (!own || !make || !set || !drop) return JNI_FALSE;
    // WPE for Android makes a session of its own and then gives it to no page: they all live in the default one.
    void *s = own();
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

// WPE 0.3.3 gives a buffer back to the page only if its fence has been signalled at the moment when the next frame is shown. If not, it looks
// again with the frame after that, and when there is none the page has no buffer left to draw the next one: the picture stands still, while the
// page goes on. It happens where the phone is slow. Here its question about the fence waits a little, and then the buffer is given back.
static struct sync_file_info *answered(int32_t fence) {
    struct pollfd p = {fence, POLLIN, 0};
    poll(&p, 1, 4);
    struct sync_file_info *i = sync_file_info(fence);
    if (i && i->status == 0) i->status = 1;
    return i;
}

// Puts [answered] in the place of sync_file_info in the table of calls of libWPEAndroidRuntime.so, and nowhere else.
static int mend(struct dl_phdr_info *lib, size_t size, void *done) {
    (void)size;
    const char *name = lib->dlpi_name ? strrchr(lib->dlpi_name, '/') : NULL;
    if (!name || strcmp(name, "/libWPEAndroidRuntime.so")) return 0;
    const ElfW(Dyn) *d = NULL;
    for (int i = 0; i < lib->dlpi_phnum; i++) if (lib->dlpi_phdr[i].p_type == PT_DYNAMIC) d = (const void *)(lib->dlpi_addr + lib->dlpi_phdr[i].p_vaddr);
    const ElfW(Rela) *calls = NULL; const ElfW(Sym) *symbols = NULL; const char *names = NULL; size_t n = 0;
    for (; d && d->d_tag != DT_NULL; d++) {
        if (d->d_tag == DT_JMPREL) calls = (const void *)(lib->dlpi_addr + d->d_un.d_ptr);
        if (d->d_tag == DT_PLTRELSZ) n = d->d_un.d_val / sizeof(ElfW(Rela));
        if (d->d_tag == DT_SYMTAB) symbols = (const void *)(lib->dlpi_addr + d->d_un.d_ptr);
        if (d->d_tag == DT_STRTAB) names = (const void *)(lib->dlpi_addr + d->d_un.d_ptr);
    }
    if (!calls || !symbols || !names) return 1;
    for (size_t i = 0; i < n; i++) {
        if (strcmp(names + symbols[ELF64_R_SYM(calls[i].r_info)].st_name, "sync_file_info")) continue;
        void **place = (void **)(lib->dlpi_addr + calls[i].r_offset);
        size_t page = (size_t)sysconf(_SC_PAGESIZE); void *start = (void *)((size_t)place & ~(page - 1));
        if (*place != (void *)sync_file_info || mprotect(start, page, PROT_READ | PROT_WRITE)) return 1;
        *place = (void *)answered;
        mprotect(start, page, PROT_READ);
        *(jboolean *)done = JNI_TRUE;
    }
    return 1;
}
JNIEXPORT jboolean JNICALL Java_com_lormusic_app_browser_KitProxy_mend(JNIEnv *env, jclass c) {
    (void)env; (void)c;
    jboolean done = JNI_FALSE;
    dl_iterate_phdr(mend, &done);
    return done;
}
