// Tells WebKit which way it has to take into the network. The Android side of WPE 0.3 has no method for it, the library underneath has.
// Nothing is linked against WebKit: its functions are asked for by name, and when they are not there, nothing happens.
#include <android/looper.h>
#include <android/sync.h>
#include <dlfcn.h>
#include <jni.h>
#include <link.h>
#include <poll.h>
#include <stddef.h>
#include <stdint.h>
#include <string.h>
#include <sys/mman.h>
#include <sys/timerfd.h>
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

// WPE 0.3.3 lets the main thread run without a rest: it hangs GLib's files into the looper of Android and always asks for "can be written", too, which
// is always true. One core is busy for as long as the app lives, page or no page. It does so because it forgets the other half: GLib also says after how
// long it wants to be called again. So here the files are asked for what GLib wants to know, and a clock calls it at its time.
typedef struct { int fd; unsigned short events, revents; } Poll; // GPollFD
static int (*query)(void *, int, int *, Poll *, int);
static int (*add)(ALooper *, int, int, int, ALooper_callbackFunc, void *);
static void (*wake)(void *);
static Poll *asked; static int asked_n, clock_fd = -1, pages;

static void ring(int ms) {
    if (clock_fd < 0) return;
    // A source which the main thread itself adds in between wakes nobody: while a page is open it is looked at now and then.
    if (pages > 0 && (ms < 0 || ms > 100)) ms = 100;
    struct itimerspec t = {{0, 0}, {0, 0}};
    if (ms >= 0) { t.it_value.tv_sec = ms / 1000; t.it_value.tv_nsec = ms % 1000 * 1000000L; if (ms == 0) t.it_value.tv_nsec = 1; }
    timerfd_settime(clock_fd, 0, &t, NULL);
}
static int rings(int fd, int events, void *data) { (void)events; (void)data; uint64_t n; if (read(fd, &n, sizeof n) > 0) wake(NULL); return 1; }
static int queried(void *context, int priority, int *timeout, Poll *files, int room) {
    int n = query(context, priority, timeout, files, room);
    if (gettid() != getpid() || n > room) return n;
    asked = files; asked_n = n;
    if (clock_fd < 0 && ALooper_forThread()) { clock_fd = timerfd_create(CLOCK_MONOTONIC, TFD_NONBLOCK | TFD_CLOEXEC); if (clock_fd >= 0) add(ALooper_forThread(), clock_fd, ALOOPER_POLL_CALLBACK, ALOOPER_EVENT_INPUT, rings, NULL); }
    ring(*timeout);
    return n;
}
// The looper collects several events and then calls one after the other. An earlier call may have read what a later one tells of; then GLib would read
// from an empty socket and wait there for ever. So each is asked once more before it is passed on.
static ALooper_callbackFunc pump;
static int heard(int fd, int events, void *data) {
    struct pollfd p = {fd, (short)((events & ALOOPER_EVENT_INPUT ? POLLIN : 0) | (events & ALOOPER_EVENT_OUTPUT ? POLLOUT : 0)), 0};
    if (poll(&p, 1, 0) <= 0) return 1;
    int now = (p.revents & POLLIN ? ALOOPER_EVENT_INPUT : 0) | (p.revents & POLLOUT ? ALOOPER_EVENT_OUTPUT : 0) | (p.revents & POLLERR ? ALOOPER_EVENT_ERROR : 0) | (p.revents & POLLHUP ? ALOOPER_EVENT_HANGUP : 0) | (p.revents & POLLNVAL ? ALOOPER_EVENT_INVALID : 0);
    return pump(fd, now, data);
}
static int added(ALooper *looper, int fd, int ident, int events, ALooper_callbackFunc call, void *data) {
    if (gettid() == getpid() && clock_fd >= 0) for (int i = 0; i < asked_n; i++) if (asked[i].fd == fd) {
        int out = 0;
        for (int j = 0; j < asked_n; j++) if (asked[j].fd == fd && asked[j].events & POLLOUT) out = 1;
        if (!out) events &= ~ALOOPER_EVENT_OUTPUT;
        pump = call;
        return add(looper, fd, ident, events, heard, data);
    }
    return add(looper, fd, ident, events, call, data);
}
JNIEXPORT void JNICALL Java_com_lormusic_app_browser_KitProxy_pages(JNIEnv *env, jclass c, jint more) { (void)env; (void)c; pages += more; if (wake) wake(NULL); }

// Puts the functions above in their places in the table of calls of libWPEAndroidRuntime.so, and nowhere else.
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
    void *glib = dlopen("libglib-2.0.so", RTLD_NOW | RTLD_NOLOAD);
    wake = glib ? (void (*)(void *))dlsym(glib, "g_main_context_wakeup") : NULL;
    if (!calls || !symbols || !names || !wake) return 1;
    // All of them or none: the files without the clock would leave GLib asleep.
    static const char *const wanted[] = {"sync_file_info", "g_main_context_query", "ALooper_addFd"};
    void *ours[] = {(void *)answered, (void *)queried, (void *)added}, **place[3] = {NULL, NULL, NULL};
    for (size_t i = 0; i < n; i++) for (int k = 0; k < 3; k++) if (!strcmp(names + symbols[ELF64_R_SYM(calls[i].r_info)].st_name, wanted[k])) place[k] = (void **)(lib->dlpi_addr + calls[i].r_offset);
    if (!place[0] || !place[1] || !place[2]) return 1;
    size_t page = (size_t)sysconf(_SC_PAGESIZE);
    for (int k = 0; k < 3; k++) if (mprotect((void *)((size_t)place[k] & ~(page - 1)), page, PROT_READ | PROT_WRITE)) return 1;
    query = (int (*)(void *, int, int *, Poll *, int))*place[1]; add = (int (*)(ALooper *, int, int, int, ALooper_callbackFunc, void *))*place[2];
    for (int k = 0; k < 3; k++) *place[k] = ours[k];
    for (int k = 0; k < 3; k++) mprotect((void *)((size_t)place[k] & ~(page - 1)), page, PROT_READ);
    *(jboolean *)done = JNI_TRUE;
    return 1;
}
JNIEXPORT jboolean JNICALL Java_com_lormusic_app_browser_KitProxy_mend(JNIEnv *env, jclass c) {
    (void)env; (void)c;
    jboolean done = JNI_FALSE;
    dl_iterate_phdr(mend, &done);
    return done;
}
