package org.mzgram.plugins;

import org.telegram.messenger.FileLog;

import java.lang.reflect.Member;
import java.lang.reflect.Method;
import java.net.Socket;
import java.net.URL;
import java.util.ArrayList;
import java.util.List;

import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XposedBridge;

public final class PluginSinkGate {

    private static volatile boolean installed;

    private static volatile long javaThreadIdLimit;

    /**
     */
    private static final ThreadLocal<Boolean> INSIDE = new ThreadLocal<>();

    private static final InheritableThreadLocal<Boolean> JAVA_STARTED = new InheritableThreadLocal<Boolean>() {
        @Override
        protected Boolean childValue(Boolean parentValue) {
            return Boolean.TRUE;
        }
    };

    /**
     *
     * {@code loadLibrary0} — hookNativeLoad.
     */
    private static final String[] DENIED_CLASSES = {
            "java.lang.ProcessBuilder",
            "java.lang.Process",
            "java.lang.ProcessImpl",
            "java.lang.UNIXProcess",
            "org.mzgram.plugins.PluginPermissions",
            "org.mzgram.plugins.PluginTrustLevel",
            "org.mzgram.plugins.PluginGrantStore",
            "org.mzgram.plugins.SignedGrantPreferences",
            "org.mzgram.plugins.PluginSinkGate",
            "org.mzgram.plugins.PluginsWatchdog",
            "org.mzgram.plugins.PluginRuntime",
            "org.mzgram.plugins.PluginServices",
            "org.mzgram.plugins.PluginAuditJournal",
            "org.mzgram.plugins.PluginDenialNotice",
            "org.mzgram.plugins.files.FilesControllerJava",
            "org.mzgram.plugins.intents.IntentsDispatcher",
            "org.mzgram.plugins.menus.MenusController",
            "libcore.io.",
            "sun.nio.fs.",
    };

    private static final String[] RAW_IO_CLASSES = {
            "android.system.Os",
    };

    private static final String[] CODE_LOADING_CLASSES = {
            "de.robv.android.xposed.",
            "dalvik.system.DexClassLoader",
            "dalvik.system.PathClassLoader",
            "dalvik.system.InMemoryDexClassLoader",
            "dalvik.system.BaseDexClassLoader",
            "java.security.KeyStore",
            "android.security.keystore.",
            "org.mvel2.",
    };

    private static final String[] NETWORK_CLASSES = {
            "java.net.URL",
            "java.net.Socket",
            "java.net.HttpURLConnection",
            "java.net.URLConnection",
            "java.net.DatagramSocket",
            "java.net.MulticastSocket",
            "java.net.ServerSocket",
            "javax.net.ssl.",
            "okhttp3.",
            "org.apache.http.",
            "java.nio.channels.SocketChannel",
            "java.nio.channels.DatagramChannel",
            "java.nio.channels.ServerSocketChannel",
    };

    private PluginSinkGate() {
    }

    public static synchronized void install() {
        if (installed) {
            return;
        }
        if (javaThreadIdLimit == 0) {
            javaThreadIdLimit = new Thread().getId();
        }
        if (!org.mzgram.plugins.xposed.XposedHooks.ensureReady()) {
            FileLog.w("PluginSinkGate: hook library unavailable, Java-side gate is off");
            return;
        }
        installed = true;
        int ok = 0;
        ok += hookDeny(Runtime.class, "exec", "run a shell command", "process");
        ok += hookDeny(ProcessBuilder.class, "start", "start a process", "process");
        ok += hookDeny(ProcessBuilder.class, "startPipeline", "start a process", "process");
        ok += hookNativeLoad();
        ok += hookNetwork(URL.class, "openConnection", "open a network connection");
        ok += hookNetwork(Socket.class, "connect", "connect to the network");
        ok += hookNetwork(java.net.DatagramSocket.class, "send", "send network data");
        ok += hookNetworkByName("sun.nio.ch.SocketChannelImpl", "connect", "connect to the network");
        ok += hookNetworkByName("sun.nio.ch.DatagramChannelImpl", "connect", "connect to the network");
        ok += hookNetworkByName("sun.nio.ch.DatagramChannelImpl", "send", "send network data");
        ok += hookOverlayWindows();
        ok += hookClassResolution();
        ok += hookMessengerSinks();
        ok += hookGrantStore();
        ok += hookPythonCallbacks();
        ok += hookFileSinks();
        ok += hookMessageDatabase();
        FileLog.d("PluginSinkGate: " + ok + " hooks installed");
    }


    private static int hookDeny(Class<?> owner, String methodName, String what, String category) {
        return hookAll(owner, methodName, new XC_MethodHook() {
            @Override
            protected void beforeHookedMethod(MethodHookParam param) {
                String pluginId = enterCheck();
                if (pluginId == null) {
                    return;
                }
                try {
                    deny(pluginId, owner.getName() + "." + methodName, category,
                            describe(param), what + " is never available to plugins", param);
                } finally {
                    leaveCheck();
                }
            }
        });
    }

    private static int hookNetwork(Class<?> owner, String methodName, String what) {
        return hookAll(owner, methodName, new XC_MethodHook() {
            @Override
            protected void beforeHookedMethod(MethodHookParam param) {
                String pluginId = enterCheck();
                if (pluginId == null) {
                    return;
                }
                try {
                    String detail = param.thisObject instanceof URL
                            ? String.valueOf(param.thisObject) : describe(param);
                    if (permitted(pluginId, PluginPermissions.NETWORK)) {
                        PluginAuditJournal.record(pluginId, owner.getName() + "." + methodName,
                                "network", detail, true);
                        return;
                    }
                    deny(pluginId, owner.getName() + "." + methodName, "network", detail,
                            "missing the 'network' permission", param);
                } finally {
                    leaveCheck();
                }
            }
        });
    }

    private static int hookNetworkByName(String className, String methodName, String what) {
        final Class<?> owner = classForName(className);
        return owner == null ? 0 : hookNetwork(owner, methodName, what);
    }

    private static int hookClassResolution() {
        XC_MethodHook hook = new XC_MethodHook() {
            @Override
            protected void beforeHookedMethod(MethodHookParam param) {
                if (param.args == null || param.args.length == 0
                        || !(param.args[0] instanceof String)) {
                    return;
                }
                if (!isGatedClassName((String) param.args[0])) {
                    return;
                }
                String pluginId = enterCheck();
                if (pluginId == null) {
                    return;
                }
                try {
                    checkClass(pluginId, (String) param.args[0], param);
                } finally {
                    leaveCheck();
                }
            }

            @Override
            protected void afterHookedMethod(MethodHookParam param) {
                if (!(param.getThrowable() instanceof ClassNotFoundException)
                        || param.args == null || param.args.length == 0
                        || !(param.args[0] instanceof String)) {
                    return;
                }
                String requested = (String) param.args[0];
                String alias = ClassAliases.resolve(requested);
                if (alias.equals(requested)) {
                    return;
                }
                boolean initialize = param.args.length > 1 && Boolean.TRUE.equals(param.args[1]);
                ClassLoader loader = param.args.length > 2 && param.args[2] instanceof ClassLoader
                        ? (ClassLoader) param.args[2]
                        : PluginSinkGate.class.getClassLoader();
                try {
                    param.setResult(Class.forName(alias, initialize, loader));
                } catch (Throwable ignored) {
                }
            }

            private void checkClass(String pluginId, String name, MethodHookParam param) {
                if (isInsideWebViewFramework()) {
                    return;
                }
                String event = param.method == null ? "loadClass" : param.method.getName();
                for (String denied : DENIED_CLASSES) {
                    if (matchesClassName(name, denied)) {
                        if (denied.endsWith(".") && !calledFromPython(null, null)) {
                            return;
                        }
                        StringBuilder trace = new StringBuilder();
                        trace.append("DENY ").append(pluginId).append(' ').append(name).append('\n');
                        for (StackTraceElement element : Thread.currentThread().getStackTrace()) {
                            trace.append("    ").append(element).append('\n');
                        }
                        android.util.Log.w("mzgram-gate", trace.toString());
                        deny(pluginId, event, "reflection", name,
                                "class " + name + " is never available to plugins", param);
                        return;
                    }
                }
                for (String loader : CODE_LOADING_CLASSES) {
                    if (matchesClassName(name, loader)) {
                        if (!permitted(pluginId, PluginPermissions.HOOKS)) {
                            deny(pluginId, event, "native", name,
                                    "missing the 'hooks' permission", param);
                        } else {
                            PluginAuditJournal.record(pluginId, event, "native", name, true);
                        }
                        return;
                    }
                }
                for (String raw : RAW_IO_CLASSES) {
                    if (!matchesClassName(name, raw)) {
                        continue;
                    }
                    if (!calledFromPython(null, null)) {
                        return;
                    }
                    if (!permitted(pluginId, PluginPermissions.HOOKS)) {
                        deny(pluginId, event, "native", name,
                                "missing the 'hooks' permission", param);
                    } else {
                        PluginAuditJournal.record(pluginId, event, "native", name, true);
                    }
                    return;
                }
                for (String prefix : NETWORK_CLASSES) {
                    if (!matchesClassName(name, prefix)) {
                        continue;
                    }
                    if (!permitted(pluginId, PluginPermissions.NETWORK)) {
                        deny(pluginId, event, "network", name,
                                "missing the 'network' permission", param);
                    } else {
                        PluginAuditJournal.record(pluginId, event, "network", name, true);
                    }
                    return;
                }
            }
        };
        return hookExact(Class.class, "forName", hook,
                String.class, boolean.class, ClassLoader.class);
    }

    private static int hookNativeLoad() {
        XC_MethodHook hook = new XC_MethodHook() {
            @Override
            protected void beforeHookedMethod(MethodHookParam param) {
                String pluginId = enterCheck();
                if (pluginId == null) {
                    return;
                }
                try {
                    String event = "Runtime." + param.method.getName();
                    String reason = allowNativeLoadReason(param);
                    if (reason != null) {
                        PluginAuditJournal.record(pluginId, event, "native",
                                describe(param) + " (" + reason + ")", true);
                        return;
                    }
                    if (PluginPermissions.has(pluginId, PluginPermissions.NATIVE)) {
                        PluginAuditJournal.record(pluginId, event, "native",
                                describe(param) + " (granted)", true);
                        return;
                    }
                    deny(pluginId, event, "native", describe(param),
                            "loading a native library needs the 'native' permission,"
                                    + " available only on the trusted level", param);
                } finally {
                    leaveCheck();
                }
            }
        };
        int count = hookAll(Runtime.class, "load0", hook);
        count += hookAll(Runtime.class, "loadLibrary0", hook);
        return count;
    }

    private static String allowNativeLoadReason(XC_MethodHook.MethodHookParam param) {
        final StackTraceElement[] stack = Thread.currentThread().getStackTrace();
        boolean firstNonInfraChecked = false;
        for (StackTraceElement element : stack) {
            if (isInfrastructureFrame(element)) {
                continue;
            }
            String cls = element.getClassName();
            if (cls.startsWith("com.chaquo.python.")) {
                if (!firstNonInfraChecked) {
                    return null;
                }
                break;
            }
            firstNonInfraChecked = true;
            if ("<clinit>".equals(element.getMethodName())) {
                return "static initializer of " + cls;
            }
            if (cls.startsWith("android.webkit.")) {
                return "webview " + cls;
            }
        }
        final Object[] args = param.args;
        final Class<?>[] types = param.method instanceof Method
                ? ((Method) param.method).getParameterTypes() : null;
        if (args != null) {
            for (int i = 0; i < args.length; i++) {
                if (args[i] instanceof Class) {
                    if (isBootClassLoader(((Class<?>) args[i]).getClassLoader())) {
                        return "platform class " + ((Class<?>) args[i]).getName();
                    }
                } else if (args[i] instanceof ClassLoader) {
                    if (isBootClassLoader((ClassLoader) args[i])) {
                        return "boot class loader";
                    }
                } else if (args[i] == null && types != null && i < types.length
                        && ClassLoader.class.isAssignableFrom(types[i])) {
                    return "boot class loader";
                }
            }
        }
        return null;
    }

    private static boolean isBootClassLoader(ClassLoader loader) {
        return loader == null || "java.lang.BootClassLoader".equals(loader.getClass().getName());
    }

    private static boolean isInsideWebViewFramework() {
        for (StackTraceElement element : Thread.currentThread().getStackTrace()) {
            if (isInfrastructureFrame(element)) {
                continue;
            }
            String cls = element.getClassName();
            if (cls.startsWith("com.chaquo.python.")) {
                return false;
            }
            if (cls.startsWith("android.webkit.")) {
                return true;
            }
        }
        return false;
    }

    private static final String[][] SEND_SINKS = {
            {"sendMessage", "send a message"},
            {"prepareSendingText", "send a message"},
            {"prepareSendingMedia", "send media"},
            {"prepareSendingPhoto", "send a photo"},
            {"prepareSendingVideo", "send a video"},
            {"prepareSendingDocument", "send a file"},
            {"prepareSendingDocuments", "send files"},
            {"prepareSendingAudioDocuments", "send audio"},
            {"prepareSendingLocation", "send a location"},
            {"sendCurrentLocation", "send a location"},
            {"prepareSendingPoll", "send a poll"},
            {"prepareSendingArticle", "send an article"},
            {"prepareSendingBotContextResult", "send an inline bot result"},
            {"sendSticker", "send a sticker"},
            {"sendGame", "send a game"},
            {"sendScreenshotMessage", "send a screenshot notice"},
            {"retrySendMessage", "resend a message"},
            {"editMessage", "edit a message"},
            {"editRichMessage", "edit a message"},
    };

    private static int hookMessengerSinks() {
        int count = 0;
        for (String[] sink : SEND_SINKS) {
            count += hookByName("org.telegram.messenger.SendMessagesHelper", sink[0],
                    PluginPermissions.MESSAGES_SEND, sink[1]);
        }
        count += hookConnectionsManager();
        count += hookCodeLoaders();
        count += hookWebView();
        count += hookIndirectDownloads();
        return count;
    }

    private static int hookGrantStore() {
        final Class<?> owner = classForName("android.app.ContextImpl");
        if (owner == null) {
            return 0;
        }
        XC_MethodHook hook = new XC_MethodHook() {
            @Override
            protected void beforeHookedMethod(MethodHookParam param) {
                if (param.args == null || param.args.length == 0) {
                    return;
                }
                if ("getSharedPreferences".equals(param.method.getName()) && sessionPrefs(param) != null) {
                    checkPath("ContextImpl.getSharedPreferences", "read app settings", false,
                            PluginSinkGate::sessionPrefs, param);
                    if (param.hasThrowable()) {
                        return;
                    }
                }
                String settingsOwner = foreignSettingsOwner(param.args[0]);
                if (!PluginGrantStore.isStore(param.args[0]) && settingsOwner == null) {
                    return;
                }
                String pluginId = enterCheck();
                if (pluginId == null) {
                    return;
                }
                try {
                    if (settingsOwner != null) {
                        if (!settingsOwner.equals(pluginId)
                                && !PluginPermissions.has(pluginId, PluginPermissions.HOOKS)) {
                            deny(pluginId, owner.getName() + "." + param.method.getName(), "settings",
                                    settingsOwner, "settings of other plugins are not available", param);
                        }
                    } else if (!PluginGrantStore.isOwnCall()) {
                        deny(pluginId, owner.getName() + "." + param.method.getName(), "settings",
                                String.valueOf(param.args[0]),
                                "plugin permissions are not available to plugins", param);
                    }
                } finally {
                    leaveCheck();
                }
            }
        };
        return hookAll(owner, "getSharedPreferences", hook)
                + hookAll(owner, "deleteSharedPreferences", hook);
    }

    /**
     * The first WebView of the process makes Android load and start the system WebView package:
     * WebViewFactory loads its dex (PathClassLoader) and its native library (Runtime.loadLibrary0),
     * then WebViewChromiumAwInit starts Chromium, whose LibraryLoader calls loadLibrary again.
     * That is the framework's own code, not code a plugin brings, so none of it needs a plugin
     * permission. Without this, a plugin that opens a WebView (the arcade games) failed whenever it
     * made the first WebView since app start. These frames never call back into plugin code, so a
     * plugin cannot use them to get around the gate; callbacks such as a JavaScript interface run
     * from other Chromium classes and stay checked.
     */
    private static boolean isSystemWebViewStartup() {
        for (StackTraceElement element : Thread.currentThread().getStackTrace()) {
            String cls = element.getClassName();
            if ("android.webkit.WebViewFactory".equals(cls)
                    || cls.endsWith(".WebViewChromiumAwInit")
                    || "org.chromium.base.library_loader.LibraryLoader".equals(cls)) {
                return true;
            }
        }
        return false;
    }

    /**
     * PluginPermissions.check for the gate: the system WebView starting up is not a plugin's
     * request, so it is allowed and the user gets no denial notice for it. The stack is walked
     * only when the permission is missing.
     */
    private static boolean permitted(String pluginId, String permission) {
        if (PluginPermissions.has(pluginId, permission) || isSystemWebViewStartup()) {
            return true;
        }
        return PluginPermissions.check(pluginId, permission);
    }

    private static String foreignSettingsOwner(Object target) {
        String name = target instanceof String ? (String) target
                : target instanceof java.io.File ? ((java.io.File) target).getName() : null;
        if (name == null || !name.startsWith(PluginsConstants.SETTINGS_PREFS_PREFIX)) {
            return null;
        }
        if (name.endsWith(".xml")) {
            name = name.substring(0, name.length() - 4);
        }
        return name.substring(PluginsConstants.SETTINGS_PREFS_PREFIX.length());
    }

    private static int hookCodeLoaders() {
        int count = 0;
        for (String className : CODE_LOADING_CLASSES) {
            final Class<?> owner = classForName(className);
            if (owner == null) {
                continue;
            }
            try {
                for (java.lang.reflect.Constructor<?> constructor : owner.getDeclaredConstructors()) {
                    org.mzgram.plugins.xposed.HookGate.prewarm(constructor);
                    XposedBridge.hookMethod(constructor, new XC_MethodHook() {
                        @Override
                        protected void beforeHookedMethod(MethodHookParam param) {
                            String pluginId = enterCheck();
                            if (pluginId == null) {
                                return;
                            }
                            try {
                                if (isInsideWebViewFramework()) {
                                    PluginAuditJournal.record(pluginId, "loadDex", "native",
                                            className + " (webview)", true);
                                    return;
                                }
                                if (permitted(pluginId, PluginPermissions.HOOKS)) {
                                    PluginAuditJournal.record(pluginId, "loadDex", "native",
                                            className, true, className.equals("dalvik.system.PathClassLoader")
                                                    ? callerStack() : null);
                                    return;
                                }
                                deny(pluginId, "loadDex", "native", className,
                                        "missing the 'hooks' permission", param);
                            } finally {
                                leaveCheck();
                            }
                        }
                    });
                    count++;
                }
            } catch (Throwable t) {
                FileLog.e("PluginSinkGate: cannot hook constructors of " + className, t);
            }
        }
        return count;
    }

    private static int hookConnectionsManager() {
        final Class<?> owner = classForName("org.telegram.tgnet.ConnectionsManager");
        if (owner == null) {
            return 0;
        }
        List<Member> targets = new ArrayList<>();
        Method widest = null;
        try {
            for (Method method : owner.getDeclaredMethods()) {
                String name = method.getName();
                if ("sendRequestSync".equals(name)) {
                    targets.add(method);
                } else if ("sendRequest".equals(name)
                        && (widest == null || method.getParameterTypes().length > widest.getParameterTypes().length)) {
                    widest = method;
                }
            }
        } catch (Throwable t) {
            FileLog.e("PluginSinkGate: cannot enumerate ConnectionsManager.sendRequest", t);
            return 0;
        }
        if (widest != null) {
            targets.add(widest);
        }
        return hookMembers(targets, new XC_MethodHook() {
            @Override
            protected void beforeHookedMethod(MethodHookParam param) {
                String pluginId = enterCheck();
                if (pluginId == null) {
                    return;
                }
                try {
                    final Object request = param.args == null || param.args.length == 0
                            ? null : param.args[0];
                    final String name = requestName(request);
                    final String permission = requestPermission(name);
                    if (permitted(pluginId, permission)) {
                        PluginAuditJournal.record(pluginId, "sendRequest", "messages", name, true);
                        return;
                    }
                    denySilently(pluginId, "sendRequest", "messages", name,
                            "missing the '" + permission + "' permission", param);
                } finally {
                    leaveCheck();
                }
            }
        });
    }

    private static int hookWebView() {
        final Class<?> owner = classForName("android.webkit.WebView");
        if (owner == null) {
            return 0;
        }
        XC_MethodHook hook = new XC_MethodHook() {
            @Override
            protected void beforeHookedMethod(MethodHookParam param) {
                String pluginId = enterCheck();
                if (pluginId == null) {
                    return;
                }
                try {
                    final String url = param.args == null || param.args.length == 0
                            ? "" : String.valueOf(param.args[0]);
                    if (!isRemoteUrl(url)) {
                        return;
                    }
                    if (permitted(pluginId, PluginPermissions.NETWORK)) {
                        PluginAuditJournal.record(pluginId, "WebView.load", "network", url, true);
                        return;
                    }
                    denySilently(pluginId, "WebView.load", "network", url,
                            "missing the 'network' permission", param);
                } finally {
                    leaveCheck();
                }
            }
        };
        int count = hookAll(owner, "loadUrl", hook);
        count += hookAll(owner, "postUrl", hook);
        count += hookAll(owner, "loadDataWithBaseURL", hook);
        return count;
    }

    private static int hookOverlayWindows() {
        final Class<?> owner = classForName("android.view.WindowManagerImpl");
        if (owner == null) {
            return 0;
        }
        return hookAll(owner, "addView", new XC_MethodHook() {
            @Override
            protected void beforeHookedMethod(MethodHookParam param) {
                if (!isSystemWindow(param)) {
                    return;
                }
                String pluginId = enterCheck();
                if (pluginId == null) {
                    return;
                }
                try {
                    if (permitted(pluginId, PluginPermissions.HOOKS)) {
                        PluginAuditJournal.record(pluginId, "WindowManager.addView", "overlay",
                                describe(param), true);
                        return;
                    }
                    deny(pluginId, "WindowManager.addView", "overlay", describe(param),
                            "missing the 'hooks' permission", param);
                } finally {
                    leaveCheck();
                }
            }
        });
    }

    private static boolean isSystemWindow(XC_MethodHook.MethodHookParam param) {
        if (param.args == null || param.args.length < 2
                || !(param.args[1] instanceof android.view.WindowManager.LayoutParams)) {
            return false;
        }
        final int type = ((android.view.WindowManager.LayoutParams) param.args[1]).type;
        return type >= android.view.WindowManager.LayoutParams.FIRST_SYSTEM_WINDOW
                && type <= android.view.WindowManager.LayoutParams.LAST_SYSTEM_WINDOW;
    }

    private static int hookIndirectDownloads() {
        int count = 0;
        count += hookRemoteUrlArgument("org.telegram.messenger.ImageLoader", "loadHttpFile",
                "download a file");
        count += hookRemoteUrlArgument("android.media.MediaPlayer", "setDataSource",
                "stream from the network");
        final Class<?> downloads = classForName("android.app.DownloadManager");
        if (downloads != null) {
            count += hookAll(downloads, "enqueue", new XC_MethodHook() {
                @Override
                protected void beforeHookedMethod(MethodHookParam param) {
                    String pluginId = enterCheck();
                    if (pluginId == null) {
                        return;
                    }
                    try {
                        if (permitted(pluginId, PluginPermissions.NETWORK)) {
                            PluginAuditJournal.record(pluginId, "DownloadManager.enqueue",
                                    "network", "", true);
                            return;
                        }
                        denySilently(pluginId, "DownloadManager.enqueue", "network", "",
                                "missing the 'network' permission", param);
                    } finally {
                        leaveCheck();
                    }
                }
            });
        }
        return count;
    }

    private static int hookRemoteUrlArgument(String className, String methodName, String what) {
        final Class<?> owner = classForName(className);
        if (owner == null) {
            return 0;
        }
        return hookAll(owner, methodName, new XC_MethodHook() {
            @Override
            protected void beforeHookedMethod(MethodHookParam param) {
                String pluginId = enterCheck();
                if (pluginId == null) {
                    return;
                }
                try {
                    String url = null;
                    if (param.args != null) {
                        for (Object arg : param.args) {
                            if (arg instanceof String) {
                                url = (String) arg;
                                break;
                            }
                        }
                    }
                    if (!isRemoteUrl(url)) {
                        return;
                    }
                    if (permitted(pluginId, PluginPermissions.NETWORK)) {
                        PluginAuditJournal.record(pluginId, methodName, "network", url, true);
                        return;
                    }
                    denySilently(pluginId, methodName, "network", url,
                            "missing the 'network' permission (" + what + ")", param);
                } finally {
                    leaveCheck();
                }
            }
        });
    }

    private static boolean isRemoteUrl(String url) {
        if (url == null) {
            return false;
        }
        String lower = url.trim().toLowerCase(java.util.Locale.ROOT);
        return lower.startsWith("http://") || lower.startsWith("https://")
                || lower.startsWith("ws://") || lower.startsWith("wss://")
                || lower.startsWith("ftp://");
    }

    static String requestName(Object request) {
        if (request == null) {
            return "";
        }
        String name = request.getClass().getName();
        name = name.substring(name.lastIndexOf('.') + 1).replace('$', '_');
        return name.startsWith("TLRPC_") ? name.substring("TLRPC_".length()) : name;
    }

    private static final String[] ACCOUNT_NAMESPACES = {"TL_auth_", "TL_account_"};

    private static final String[] PAYMENT_NAMESPACES = {"TL_payments_", "TL_stars_"};

    private static final java.util.Set<String> SENSITIVE_ACCOUNT_READS = new java.util.HashSet<>(java.util.Arrays.asList(
            "getAuthorizations", "getPassword", "getTmpPassword", "getAuthorizationForm",
            "getWebAuthorizations", "getAllSecureValues", "getSecureValue", "getPasswordSettings"));

    private static final java.util.Set<String> ROUTINE_ACCOUNT_WRITES = new java.util.HashSet<>(java.util.Arrays.asList(
            "updateStatus", "updateNotifySettings", "updateDeviceLocked"));

    private static final String[] READ_VERBS = {"get", "search", "check", "resolve", "read", "fetch"};

    static String requestPermission(String name) {
        String method = null;
        String namespace = null;
        for (String prefix : ACCOUNT_NAMESPACES) {
            if (name.startsWith(prefix)) {
                namespace = prefix;
            }
        }
        if (namespace != null) {
            method = name.substring(namespace.length());
            if ("TL_auth_".equals(namespace)) {
                return PluginPermissions.HOOKS;
            }
            if (ROUTINE_ACCOUNT_WRITES.contains(method)) {
                return PluginPermissions.MESSAGES_SEND;
            }
            if (method.startsWith("get") && !SENSITIVE_ACCOUNT_READS.contains(method)) {
                return PluginPermissions.MESSAGES_READ;
            }
            return PluginPermissions.HOOKS;
        }
        for (String prefix : PAYMENT_NAMESPACES) {
            if (name.startsWith(prefix)) {
                return isReadVerb(name.substring(prefix.length()))
                        ? PluginPermissions.MESSAGES_READ : PluginPermissions.HOOKS;
            }
        }
        if (name.endsWith("_acceptUrlAuth") || name.endsWith("_requestUrlAuth")
                || name.endsWith("_editCreator")) {
            return PluginPermissions.HOOKS;
        }
        int separator = name.indexOf('_', name.startsWith("TL_") ? 3 : 0);
        String verb = separator < 0 ? name : name.substring(separator + 1);
        return isReadVerb(verb) ? PluginPermissions.MESSAGES_READ : PluginPermissions.MESSAGES_SEND;
    }

    private static boolean isReadVerb(String method) {
        for (String verb : READ_VERBS) {
            if (method.startsWith(verb)) {
                return true;
            }
        }
        return false;
    }

    private static Class<?> classForName(String name) {
        try {
            return Class.forName(name, false, PluginSinkGate.class.getClassLoader());
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static int hookByName(String className, String methodName,
                                  String permission, String what) {
        final Class<?> owner = classForName(className);
        if (owner == null) {
            return 0;
        }
        return hookAll(owner, methodName, new XC_MethodHook() {
            @Override
            protected void beforeHookedMethod(MethodHookParam param) {
                String pluginId = enterCheck();
                if (pluginId == null) {
                    return;
                }
                try {
                    if (permitted(pluginId, permission)) {
                        PluginAuditJournal.record(pluginId, methodName, categoryFor(permission),
                                describe(param), true);
                        return;
                    }
                    denySilently(pluginId, methodName, categoryFor(permission), describe(param),
                            "missing the '" + permission + "' permission", param);
                } finally {
                    leaveCheck();
                }
            }
        });
    }

    private static String categoryFor(String permission) {
        if (PluginPermissions.FILES.equals(permission)) {
            return "files";
        }
        if (PluginPermissions.INTENTS.equals(permission)) {
            return "intents";
        }
        return "messages";
    }


    private static int hookPythonCallbacks() {
        return hookAll(com.chaquo.python.PyInvocationHandler.class, "invoke", new XC_MethodHook() {
            @Override
            protected void beforeHookedMethod(MethodHookParam param) {
                PluginRuntime.enterPython();
            }

            @Override
            protected void afterHookedMethod(MethodHookParam param) {
                PluginRuntime.exitPython();
                Throwable error = param.getThrowable();
                if (error == null) {
                    return;
                }
                if (isStalePythonProxy(error)) {
                    FileLog.w("PluginSinkGate: dropped a callback into an unloaded plugin ("
                            + describeProxiedMethod(param) + ")");
                } else {
                    reportCallbackError(param, error);
                }
                param.setResult(zeroValueFor(proxiedMethod(param)));
            }
        });
    }

    private interface PathOf {
        Object path(XC_MethodHook.MethodHookParam param);
    }

    private static int hookFileSinks() {
        int count = 0;
        Class<?> ioBridge = classForName("libcore.io.IoBridge");
        if (ioBridge != null) {
            count += hookOpenSink(ioBridge, "open", "open a file", p -> arg(p, 0));
        }
        count += hookPathSink(java.io.File.class, "delete", "delete a file", p -> p.thisObject);
        count += hookOpenSink(java.io.File.class, "renameTo", "rename a file",
                p -> new Object[]{p.thisObject, arg(p, 0)});
        Class<?> os = classForName("android.system.Os");
        if (os != null) {
            count += hookOpenSink(os, "open", "open a file", p -> arg(p, 0));
            count += hookPathSink(os, "remove", "delete a file", p -> arg(p, 0));
            count += hookOpenSink(os, "rename", "rename a file", p -> new Object[]{arg(p, 0), arg(p, 1)});
            count += hookOpenSink(os, "link", "link a file", p -> new Object[]{arg(p, 0), arg(p, 1)});
            count += hookOpenSink(os, "symlink", "link a file",
                    p -> new Object[]{linkTarget(arg(p, 0), arg(p, 1)), arg(p, 1)});
            count += hookDeny(os, "execv", "replace the process image", "process");
            count += hookDeny(os, "execve", "replace the process image", "process");
        }
        Class<?> pfd = classForName("android.os.ParcelFileDescriptor");
        if (pfd != null) {
            count += hookOpenSink(pfd, "open", "open a file", p -> arg(p, 0));
        }
        Class<?> nio = classForName("sun.nio.fs.UnixNativeDispatcher");
        if (nio != null) {
            unixExceptionConstructor = findUnixExceptionConstructor();
            count += hookOpenSink(nio, "open", "open a file", p -> arg(p, 0));
            count += hookOpenSink(nio, "openat", "open a file", p -> pathAt(arg(p, 0), arg(p, 1)));
            count += hookOpenSink(nio, "fopen", "open a file", p -> arg(p, 0));
            count += hookOpenSink(nio, "link", "link a file", p -> new Object[]{arg(p, 0), arg(p, 1)});
            count += hookOpenSink(nio, "symlink", "link a file",
                    p -> new Object[]{linkTarget(arg(p, 0), arg(p, 1)), arg(p, 1)});
            count += hookOpenSink(nio, "rename", "rename a file", p -> new Object[]{arg(p, 0), arg(p, 1)});
            count += hookOpenSink(nio, "renameat", "rename a file",
                    p -> new Object[]{pathAt(arg(p, 0), arg(p, 1)), pathAt(arg(p, 2), arg(p, 3))});
            count += hookPathSink(nio, "unlink", "delete a file", p -> arg(p, 0));
            count += hookPathSink(nio, "unlinkat", "delete a file", p -> pathAt(arg(p, 0), arg(p, 1)));
        }
        Class<?> sqlite = classForName("android.database.sqlite.SQLiteDatabase");
        if (sqlite != null) {
            count += hookOpenSink(sqlite, "openDatabase", "open a database", p -> arg(p, 0));
            count += hookOpenSink(sqlite, "openOrCreateDatabase", "open a database", p -> arg(p, 0));
            count += hookSqliteAttach(sqlite);
        }
        Class<?> appSqlite = classForName("org.telegram.SQLite.SQLiteDatabase");
        if (appSqlite != null) {
            try {
                for (java.lang.reflect.Constructor<?> constructor : appSqlite.getDeclaredConstructors()) {
                    org.mzgram.plugins.xposed.HookGate.prewarm(constructor);
                    XposedBridge.hookMethod(constructor, pathHook("SQLiteDatabase", "open a database", true, p -> arg(p, 0)));
                    count++;
                }
            } catch (Throwable t) {
                FileLog.e("PluginSinkGate: cannot hook " + appSqlite.getName(), t);
            }
        }
        Class<?> context = classForName("android.app.ContextImpl");
        if (context != null) {
            count += hookOpenSink(context, "openOrCreateDatabase", "open a database", p -> contextDatabase(p));
            count += hookPathSink(context, "deleteDatabase", "delete a database", p -> contextDatabase(p));
            count += hookPathSink(context, "deleteFile", "delete a file", p -> contextFile(p));
            count += hookOpenSink(context, "openFileInput", "open a file", p -> contextFile(p));
            count += hookOpenSink(context, "openFileOutput", "open a file", p -> contextFile(p));
        }
        return count;
    }

    private static final String[] MESSAGE_STORAGE_READS = {
            "getMessage",
            "getMessages",
            "getMessagesInternal",
            "getMessageWithCustomParamsOnlyInternal",
            "getEphemeralMessages",
            "getEphemeralMessagesInternal",
            "searchSavedByTag",
            "getWidgetDialogs",
            "loadTopics",
    };

    private static final String[] MESSAGE_CONTROLLER_READS = {
            "loadMessages",
    };

    private static final String[] SQLITE_DATABASE_ACCESS = {
            "queryFinalized",
            "executeFast",
            "executeInt",
            "tableExists",
            "beginTransaction",
            "commitTransaction",
            "close",
    };

    private static volatile java.lang.reflect.Field storageInstances;

    private static volatile java.lang.reflect.Field storageDatabase;

    private static int hookMessageDatabase() {
        int count = 0;
        XC_MethodHook reads = directMessageReadHook();
        Class<?> storage = classForName("org.telegram.messenger.MessagesStorage");
        if (storage != null) {
            count += hookPublic(storage, MESSAGE_STORAGE_READS, reads);
        }
        Class<?> controller = classForName("org.telegram.messenger.MessagesController");
        if (controller != null) {
            count += hookPublic(controller, MESSAGE_CONTROLLER_READS, reads);
        }
        Class<?> database = classForName("org.telegram.SQLite.SQLiteDatabase");
        if (database != null) {
            count += hookPublic(database, SQLITE_DATABASE_ACCESS, messageDatabaseHook(false));
        }
        Class<?> statement = classForName("org.telegram.SQLite.SQLitePreparedStatement");
        if (statement != null) {
            XC_MethodHook construction = messageDatabaseHook(true);
            try {
                for (java.lang.reflect.Constructor<?> constructor : statement.getDeclaredConstructors()) {
                    org.mzgram.plugins.xposed.HookGate.prewarm(constructor);
                    XposedBridge.hookMethod(constructor, construction);
                    count++;
                }
            } catch (Throwable t) {
                FileLog.e("PluginSinkGate: cannot hook " + statement.getName(), t);
            }
        }
        return count;
    }

    private static XC_MethodHook directMessageReadHook() {
        return new XC_MethodHook() {
            @Override
            protected void beforeHookedMethod(MethodHookParam param) {
                String pluginId = enterCheck();
                if (pluginId == null) {
                    return;
                }
                try {
                    if (!directFromPython()) {
                        return;
                    }
                    String event = memberEvent(param);
                    if (PluginPermissions.check(pluginId, PluginPermissions.MESSAGES_READ, event)) {
                        PluginAuditJournal.record(pluginId, event, "messages", describe(param), true);
                        return;
                    }
                    denySilently(pluginId, event, "messages", describe(param),
                            "missing the '" + PluginPermissions.MESSAGES_READ + "' permission", param);
                } finally {
                    leaveCheck();
                }
            }
        };
    }

    private static XC_MethodHook messageDatabaseHook(boolean constructor) {
        return new XC_MethodHook() {
            @Override
            protected void beforeHookedMethod(MethodHookParam param) {
                if (PluginRuntime.current() == null && !PluginRuntime.isPythonActive()) {
                    return;
                }
                String pluginId = enterCheck(false);
                if (pluginId == null) {
                    return;
                }
                try {
                    if (PluginPermissions.has(pluginId, PluginPermissions.MESSAGES_READ)) {
                        return;
                    }
                    Object sql = constructor ? arg(param, 1)
                            : "tableExists".equals(param.method.getName()) ? null : arg(param, 0);
                    String target = isMessageDatabase(constructor ? arg(param, 0) : param.thisObject)
                            ? MESSAGE_DATABASE : attachesDatabase(sql) ? "ATTACH" : null;
                    if (target == null
                            || (PluginPermissions.has(pluginId, PluginPermissions.HOOKS) && !directFromPython())) {
                        return;
                    }
                    String event = memberEvent(param);
                    PluginPermissions.check(pluginId, PluginPermissions.MESSAGES_READ, event);
                    PluginAuditJournal.record(pluginId, event, "messages", target, false, callerStack());
                    refuseFileAccess(param, target);
                } finally {
                    leaveCheck();
                }
            }
        };
    }

    private static String memberEvent(XC_MethodHook.MethodHookParam param) {
        return param.method.getDeclaringClass().getSimpleName() + "."
                + (param.method instanceof Method ? param.method.getName() : "<init>");
    }

    private static boolean isMessageDatabase(Object database) {
        if (database == null) {
            return false;
        }
        try {
            java.lang.reflect.Field instances = storageInstances;
            java.lang.reflect.Field handle = storageDatabase;
            if (instances == null || handle == null) {
                instances = org.telegram.messenger.MessagesStorage.class.getDeclaredField("Instance");
                instances.setAccessible(true);
                handle = org.telegram.messenger.MessagesStorage.class.getDeclaredField("database");
                handle.setAccessible(true);
                storageDatabase = handle;
                storageInstances = instances;
            }
            Object[] all = (Object[]) instances.get(null);
            if (all == null) {
                return false;
            }
            for (Object one : all) {
                if (one != null && handle.get(one) == database) {
                    return true;
                }
            }
            return false;
        } catch (Throwable t) {
            return true;
        }
    }

    private static boolean attachesDatabase(Object sql) {
        if (!(sql instanceof String)) {
            return false;
        }
        String text = (String) sql;
        int length = text.length();
        int at = 0;
        while (at < length) {
            if (Character.isWhitespace(text.charAt(at)) || text.charAt(at) == ';') {
                at++;
            } else if (text.startsWith("--", at)) {
                int end = text.indexOf('\n', at);
                at = end < 0 ? length : end + 1;
            } else if (text.startsWith("/*", at)) {
                int end = text.indexOf("*/", at + 2);
                at = end < 0 ? length : end + 2;
            } else {
                break;
            }
        }
        int end = at + "attach".length();
        return text.regionMatches(true, at, "attach", 0, "attach".length())
                && (end == length || !isSqlWordChar(text.charAt(end)));
    }

    private static boolean isSqlWordChar(char c) {
        return Character.isLetterOrDigit(c) || c == '_' || c == '$';
    }

    private static Object arg(XC_MethodHook.MethodHookParam param, int index) {
        return param.args == null || param.args.length <= index ? null : param.args[index];
    }

    private static Object contextFile(XC_MethodHook.MethodHookParam param) {
        Object name = arg(param, 0);
        if (!(name instanceof String) || !(param.thisObject instanceof android.content.Context)) {
            return name;
        }
        return new java.io.File(((android.content.Context) param.thisObject).getFilesDir(), (String) name);
    }

    private static Object contextDatabase(XC_MethodHook.MethodHookParam param) {
        Object name = arg(param, 0);
        if (!(name instanceof String) || !(param.thisObject instanceof android.content.Context)) {
            return name;
        }
        return ((android.content.Context) param.thisObject).getDatabasePath((String) name);
    }

    private static Object sessionPrefs(XC_MethodHook.MethodHookParam param) {
        Object name = arg(param, 0);
        String text = name instanceof java.io.File ? ((java.io.File) name).getName()
                : name instanceof String ? (String) name : null;
        if (text == null || !(text.startsWith("userconfing") || text.startsWith("userconfig"))
                || !(param.thisObject instanceof android.content.Context)) {
            return null;
        }
        java.io.File dir = new java.io.File(((android.content.Context) param.thisObject).getFilesDir().getParentFile(), "shared_prefs");
        return new java.io.File(dir, text.endsWith(".xml") ? text : text + ".xml");
    }

    private static int hookPathSink(Class<?> owner, String methodName, String what, PathOf pathOf) {
        return hookAll(owner, methodName, pathHook(owner.getSimpleName() + "." + methodName, what, false, pathOf));
    }

    private static int hookOpenSink(Class<?> owner, String methodName, String what, PathOf pathOf) {
        return hookAll(owner, methodName, pathHook(owner.getSimpleName() + "." + methodName, what, true, pathOf));
    }

    private static XC_MethodHook pathHook(String event, String what, boolean guardsAppSecrets, PathOf pathOf) {
        return new XC_MethodHook() {
            @Override
            protected void beforeHookedMethod(MethodHookParam param) {
                checkPath(event, what, guardsAppSecrets, pathOf, param);
            }
        };
    }

    private static boolean appThreadOutsidePlugins() {
        return PluginRuntime.current() == null && !PluginRuntime.isPythonActive()
                && Boolean.TRUE.equals(JAVA_STARTED.get());
    }

    private static void checkPath(String event, String what, boolean guardsAppSecrets, PathOf pathOf,
                                  XC_MethodHook.MethodHookParam param) {
        if (appThreadOutsidePlugins()) {
            return;
        }
        if (guardsAppSecrets && refuseAppSecret(event, pathOf, param)) {
            return;
        }
        String pluginId = enterCheck();
        if (pluginId == null) {
            return;
        }
        try {
            Object target = pathOf.path(param);
            if (target == null || !directFromPython()) {
                return;
            }
            Object[] targets = target instanceof Object[] ? (Object[]) target : new Object[]{target};
            final boolean write = isWriteAccess(param);
            for (Object one : targets) {
                if (one == null) {
                    continue;
                }
                String path = one instanceof java.io.File
                        ? ((java.io.File) one).getAbsolutePath() : String.valueOf(one);
                String permission = PythonPluginsEngine.getInstance().pathPermission(pluginId, path, write);
                if (permission == null) {
                    continue;
                }
                if (permitted(pluginId, permission)) {
                    PluginAuditJournal.record(pluginId, event, "files", path, true);
                    continue;
                }
                deny(pluginId, event, "files", path,
                        what + " outside its folder needs the '" + permission + "' permission", param);
                return;
            }
        } finally {
            leaveCheck();
        }
    }

    private static int hookSqliteAttach(Class<?> sqlite) {
        XC_MethodHook hook = new XC_MethodHook() {
            @Override
            protected void beforeHookedMethod(MethodHookParam param) {
                if (appThreadOutsidePlugins() || param.args == null) {
                    return;
                }
                String sql = null;
                for (Object one : param.args) {
                    if (one instanceof String) {
                        sql = (String) one;
                        break;
                    }
                }
                if (sql == null || !sql.toUpperCase(java.util.Locale.ROOT).contains("ATTACH")) {
                    return;
                }
                String pluginId = enterCheck();
                if (pluginId == null) {
                    return;
                }
                try {
                    String event = "SQLiteDatabase." + param.method.getName();
                    String detail = sql.length() > 200 ? sql.substring(0, 200) : sql;
                    if (permitted(pluginId, PluginPermissions.HOOKS)) {
                        PluginAuditJournal.record(pluginId, event, "files", detail, true);
                        return;
                    }
                    deny(pluginId, event, "files", detail,
                            "attaching another database needs the 'hooks' permission", param);
                } finally {
                    leaveCheck();
                }
            }
        };
        return hookAll(sqlite, "execSQL", hook)
                + hookAll(sqlite, "rawQuery", hook)
                + hookAll(sqlite, "rawQueryWithFactory", hook)
                + hookAll(sqlite, "compileStatement", hook);
    }

    private static boolean isWriteAccess(XC_MethodHook.MethodHookParam param) {
        if (!(param.method instanceof java.lang.reflect.Method)) {
            return true;
        }
        switch (param.method.getName()) {
            case "open":
                if (param.method.getDeclaringClass() == android.os.ParcelFileDescriptor.class) {
                    Object mode = arg(param, 1);
                    return !(mode instanceof Integer) || ((Integer) mode & (android.os.ParcelFileDescriptor.MODE_WRITE_ONLY
                            | android.os.ParcelFileDescriptor.MODE_CREATE | android.os.ParcelFileDescriptor.MODE_TRUNCATE
                            | android.os.ParcelFileDescriptor.MODE_APPEND)) != 0;
                }
                return openFlagsWrite(arg(param, 1));
            case "openat":
                return openFlagsWrite(arg(param, 2));
            case "fopen": {
                Object mode = arg(param, 1);
                if (!(mode instanceof String)) {
                    return true;
                }
                String text = (String) mode;
                return text.indexOf('w') >= 0 || text.indexOf('a') >= 0 || text.indexOf('+') >= 0;
            }
            case "openDatabase": {
                Object flags = arg(param, 2);
                return !(flags instanceof Integer)
                        || ((Integer) flags & android.database.sqlite.SQLiteDatabase.OPEN_READONLY) == 0;
            }
            case "openFileInput":
            case "getSharedPreferences":
                return false;
            default:
                return true;
        }
    }

    private static boolean openFlagsWrite(Object flags) {
        if (!(flags instanceof Integer)) {
            return true;
        }
        return ((Integer) flags & (android.system.OsConstants.O_WRONLY | android.system.OsConstants.O_RDWR
                | android.system.OsConstants.O_CREAT | android.system.OsConstants.O_TRUNC
                | android.system.OsConstants.O_APPEND)) != 0;
    }

    private static final String SESSION_FILE = "tgnet.dat";

    private static final String MESSAGE_DATABASE = "cache4.db";

    private static final int AT_FDCWD = -100;

    private static volatile String appDataDirName;

    private static volatile java.lang.reflect.Constructor<?> unixExceptionConstructor;

    private static boolean refuseAppSecret(String event, PathOf pathOf, XC_MethodHook.MethodHookParam param) {
        Object target;
        try {
            target = pathOf.path(param);
        } catch (Throwable t) {
            return false;
        }
        if (target instanceof Object[]) {
            for (Object one : (Object[]) target) {
                if (refuseAppSecretPath(event, one, param)) {
                    return true;
                }
            }
            return false;
        }
        return refuseAppSecretPath(event, target, param);
    }

    private static boolean refuseAppSecretPath(String event, Object target, XC_MethodHook.MethodHookParam param) {
        String raw = target instanceof java.io.File ? ((java.io.File) target).getPath() : pathText(target);
        if (raw == null || !mayNameAppSecret(raw)) {
            return false;
        }
        String path = canonicalPath(raw);
        String permission = appSecretPermission(path);
        if (permission == null || Boolean.TRUE.equals(INSIDE.get())) {
            return false;
        }
        String pluginId = enterCheck();
        if (pluginId == null) {
            if (!PluginPermissions.HOOKS.equals(permission) || PluginPermissions.isUnsafeMode()) {
                return false;
            }
            FileLog.w("PluginSinkGate: denied " + event + " of " + path + " outside any plugin");
            refuseFileAccess(param, path);
            return true;
        }
        try {
            if (PluginPermissions.check(pluginId, permission)) {
                PluginAuditJournal.record(pluginId, event, "files", path, true);
                return false;
            }
            PluginAuditJournal.record(pluginId, event, "files", path, false, callerStack());
            FileLog.w("PluginSinkGate: denied " + event + " of " + path + " to plugin " + pluginId
                    + " — missing the '" + permission + "' permission");
            refuseFileAccess(param, path);
            return true;
        } finally {
            leaveCheck();
        }
    }

    private static boolean mayNameAppSecret(String raw) {
        return raw.endsWith(SESSION_FILE) || raw.contains(MESSAGE_DATABASE)
                || raw.contains("/proc/") || raw.contains("/fd/") || !raw.startsWith("/");
    }

    private static String canonicalPath(String raw) {
        try {
            return (raw.startsWith("/") ? new java.io.File(raw) : new java.io.File("/proc/self/cwd", raw))
                    .getCanonicalPath();
        } catch (Throwable t) {
            return raw;
        }
    }

    private static String appSecretPermission(String path) {
        java.io.File file = new java.io.File(path);
        String name = file.getName();
        String permission = SESSION_FILE.equals(name) ? PluginPermissions.HOOKS
                : name.startsWith(MESSAGE_DATABASE) ? PluginPermissions.MESSAGES_READ : null;
        if (permission == null) {
            return null;
        }
        java.io.File dir = file.getParentFile();
        if (dir != null && isAccountDir(dir.getName())) {
            dir = dir.getParentFile();
        }
        if (dir == null || !"files".equals(dir.getName())) {
            return null;
        }
        String dataDir = appDataDirName();
        java.io.File parent = dir.getParentFile();
        return dataDir == null || (parent != null && dataDir.equals(parent.getName())) ? permission : null;
    }

    private static boolean isAccountDir(String name) {
        int prefix = "account".length();
        if (name.length() <= prefix || !name.startsWith("account")) {
            return false;
        }
        for (int i = prefix; i < name.length(); i++) {
            char c = name.charAt(i);
            if (c < '0' || c > '9') {
                return false;
            }
        }
        return true;
    }

    private static String appDataDirName() {
        String name = appDataDirName;
        if (name == null) {
            try {
                android.content.Context context = org.telegram.messenger.ApplicationLoader.applicationContext;
                if (context != null) {
                    name = new java.io.File(context.getApplicationInfo().dataDir).getName();
                    appDataDirName = name;
                }
            } catch (Throwable ignored) {
            }
        }
        return name;
    }

    private static void refuseFileAccess(XC_MethodHook.MethodHookParam param, String path) {
        String message = path + ": EACCES (Permission denied)";
        String owner = param.method.getDeclaringClass().getName();
        String method = param.method.getName();
        if (owner.equals("android.system.Os")) {
            param.setThrowable(new android.system.ErrnoException(method, android.system.OsConstants.EACCES));
        } else if (owner.equals("sun.nio.fs.UnixNativeDispatcher")) {
            param.setThrowable(unixDenial(message));
        } else if (owner.startsWith("org.telegram.SQLite.")) {
            param.setThrowable(new org.telegram.SQLite.SQLiteException(message));
        } else if (owner.equals("java.io.File")) {
            param.setResult(Boolean.FALSE);
        } else if (owner.startsWith("android.database.sqlite.") || method.equals("openOrCreateDatabase")) {
            param.setThrowable(new android.database.sqlite.SQLiteCantOpenDatabaseException(message));
        } else {
            param.setThrowable(new java.io.FileNotFoundException(message));
        }
    }

    private static Throwable unixDenial(String message) {
        java.lang.reflect.Constructor<?> constructor = unixExceptionConstructor;
        if (constructor != null) {
            try {
                return (Throwable) constructor.newInstance(android.system.OsConstants.EACCES);
            } catch (Throwable ignored) {
            }
        }
        return new java.io.FileNotFoundException(message);
    }

    private static java.lang.reflect.Constructor<?> findUnixExceptionConstructor() {
        Class<?> type = classForName("sun.nio.fs.UnixException");
        if (type == null) {
            return null;
        }
        try {
            java.lang.reflect.Constructor<?> constructor = type.getDeclaredConstructor(int.class);
            constructor.setAccessible(true);
            return constructor;
        } catch (Throwable t) {
            return null;
        }
    }

    private static String pathText(Object path) {
        return path instanceof byte[] ? new String((byte[]) path, java.nio.charset.StandardCharsets.UTF_8)
                : path == null ? null : String.valueOf(path);
    }

    private static Object pathAt(Object dfd, Object path) {
        String text = pathText(path);
        if (text == null || text.startsWith("/") || !(dfd instanceof Integer) || (Integer) dfd == AT_FDCWD) {
            return text;
        }
        return "/proc/self/fd/" + dfd + "/" + text;
    }

    private static Object linkTarget(Object target, Object link) {
        String text = pathText(target);
        if (text == null || text.startsWith("/") || link == null) {
            return text;
        }
        java.io.File parent = new java.io.File(pathText(link)).getParentFile();
        return parent == null ? text : new java.io.File(parent, text).getPath();
    }

    private static boolean calledFromPython(String skipClass, String skipMethod) {
        boolean skipped = skipClass == null;
        for (StackTraceElement element : Thread.currentThread().getStackTrace()) {
            if (isInfrastructureFrame(element)) {
                continue;
            }
            if (!skipped && skipClass.equals(element.getClassName())
                    && skipMethod.equals(element.getMethodName())) {
                skipped = true;
                continue;
            }
            return element.getClassName().startsWith("com.chaquo.python.");
        }
        return true;
    }

    private static boolean directFromPython() {
        StackTraceElement[] stack = Thread.currentThread().getStackTrace();
        for (StackTraceElement element : stack) {
            String cls = element.getClassName();
            if (isInfrastructureFrame(element) || cls.startsWith("java.io.")
                    || cls.startsWith("java.util.zip.") || cls.startsWith("java.nio.")
                    || cls.startsWith("libcore.") || cls.startsWith("sun.nio.")
                    || cls.startsWith("android.database.sqlite.") || cls.startsWith("org.telegram.SQLite.")
                    || cls.startsWith("android.app.ContextImpl") || cls.startsWith("android.content.ContextWrapper")
                    || cls.startsWith("android.app.SharedPreferencesImpl")) {
                continue;
            }
            return cls.startsWith("com.chaquo.python.");
        }
        return true;
    }

    private static void reportCallbackError(XC_MethodHook.MethodHookParam param, Throwable error) {
        String where = describeProxiedMethod(param);
        if (isPermissionDenial(error)) {
            FileLog.w("PluginSinkGate: permission denied in " + where + ": " + error.getMessage());
            return;
        }
        String pluginId = PluginRuntime.current();
        if (pluginId != null) {
            PluginsWatchdog watchdog = null;
            try {
                watchdog = PluginsController.getInstance().getWatchdog();
            } catch (Throwable ignored) {
            }
            if (watchdog != null) {
                try {
                    watchdog.handlePluginError(pluginId, error);
                    return;
                } catch (Throwable t) {
                    FileLog.e("PluginSinkGate: watchdog.handlePluginError failed", t);
                }
            }
        }
        FileLog.e("PluginSinkGate: callback " + where + " failed", error);
    }

    private static boolean isPermissionDenial(Throwable error) {
        Throwable current = error;
        for (int depth = 0; current != null && depth < 8; depth++) {
            if (current instanceof SecurityException) {
                return true;
            }
            String message = current.getMessage();
            if (message != null && message.startsWith("PermissionError:")) {
                return true;
            }
            Throwable cause = current.getCause();
            current = cause == current ? null : cause;
        }
        return false;
    }

    private static boolean isStalePythonProxy(Throwable error) {
        Throwable current = error;
        for (int depth = 0; current != null && depth < 8; depth++) {
            String message = current.getMessage();
            if (message != null && (message.contains("_chaquopyGetDict")
                    || message.contains("_chaquopySetDict"))) {
                return true;
            }
            Throwable cause = current.getCause();
            current = cause == current ? null : cause;
        }
        return false;
    }

    private static Method proxiedMethod(XC_MethodHook.MethodHookParam param) {
        Object[] args = param.args;
        if (args != null && args.length > 1 && args[1] instanceof Method) {
            return (Method) args[1];
        }
        return null;
    }

    private static String describeProxiedMethod(XC_MethodHook.MethodHookParam param) {
        Method method = proxiedMethod(param);
        return method == null ? "unknown method"
                : method.getDeclaringClass().getName() + "." + method.getName();
    }

    private static Object zeroValueFor(Method method) {
        Class<?> type = method == null ? null : method.getReturnType();
        if (type == null || !type.isPrimitive() || type == void.class) {
            return null;
        }
        if (type == boolean.class) {
            return Boolean.FALSE;
        }
        if (type == char.class) {
            return (char) 0;
        }
        if (type == byte.class) {
            return (byte) 0;
        }
        if (type == short.class) {
            return (short) 0;
        }
        if (type == int.class) {
            return 0;
        }
        if (type == long.class) {
            return 0L;
        }
        if (type == float.class) {
            return 0f;
        }
        return 0d;
    }

    public static boolean allowDatabaseAccess() {
        if (!installed || (PluginRuntime.current() == null && !PluginRuntime.isPythonActive() && !calledFromNative())) {
            return true;
        }
        String pluginId = enterCheck();
        if (pluginId == null) {
            return true;
        }
        try {
            if (permitted(pluginId, PluginPermissions.MESSAGES_READ)) {
                PluginAuditJournal.record(pluginId, "getDatabase", "messages", "", true);
                return true;
            }
            if (PluginPermissions.isUnsafeMode()) {
                PluginAuditJournal.record(pluginId, "getDatabase", "messages", "", true);
                return true;
            }
            PluginAuditJournal.record(pluginId, "getDatabase", "messages", "", false);
            FileLog.w("PluginSinkGate: skipped getDatabase for plugin " + pluginId
                    + " — missing the '" + PluginPermissions.MESSAGES_READ + "' permission");
            return false;
        } finally {
            leaveCheck();
        }
    }

    public static boolean allowSessionPreferences() {
        if (!installed || (PluginRuntime.current() == null && !PluginRuntime.isPythonActive())) {
            return true;
        }
        String pluginId = enterCheck(false);
        if (pluginId == null) {
            return true;
        }
        try {
            if (!calledFromPython("org.telegram.messenger.UserConfig", "getPreferences")) {
                return true;
            }
            if (PluginPermissions.check(pluginId, PluginPermissions.HOOKS)) {
                PluginAuditJournal.record(pluginId, "UserConfig.getPreferences", "files", "userconfig", true);
                return true;
            }
            PluginAuditJournal.record(pluginId, "UserConfig.getPreferences", "files", "userconfig", false);
            FileLog.w("PluginSinkGate: skipped UserConfig.getPreferences for plugin " + pluginId
                    + " — missing the '" + PluginPermissions.HOOKS + "' permission");
            return false;
        } finally {
            leaveCheck();
        }
    }

    public static String callingPlugin() {
        if (PluginRuntime.current() == null && !PluginRuntime.isPythonActive() && !calledFromNative()) {
            return null;
        }
        String pluginId = enterCheck();
        if (pluginId != null) {
            leaveCheck();
        }
        return pluginId;
    }

    public static boolean refuseForeign(String targetPluginId, String what) {
        String pluginId = callingPlugin();
        if (pluginId == null || pluginId.equals(targetPluginId)) {
            return false;
        }
        if (PluginPermissions.has(pluginId, PluginPermissions.HOOKS)) {
            return false;
        }
        PluginAuditJournal.record(pluginId, what, "engine", String.valueOf(targetPluginId), false);
        FileLog.w("PluginSinkGate: refused " + what + " on " + targetPluginId + " from plugin " + pluginId);
        return true;
    }

    public static boolean refuseFromPlugin(String what, boolean allowTrusted) {
        String pluginId = callingPlugin();
        if (pluginId == null) {
            return false;
        }
        if (allowTrusted && PluginPermissions.has(pluginId, PluginPermissions.HOOKS)) {
            return false;
        }
        PluginAuditJournal.record(pluginId, what, "engine", "", false);
        FileLog.w("PluginSinkGate: refused " + what + " from plugin " + pluginId);
        return true;
    }

    private static String enterCheck() {
        return enterCheck(true);
    }

    private static String enterCheck(boolean probeNative) {
        if (Boolean.TRUE.equals(INSIDE.get())) {
            return null;
        }
        String pluginId = PluginRuntime.current();
        if (pluginId == null) {
            if (!PluginRuntime.isPythonActive() && !(probeNative && calledFromNative())) {
                return null;
            }
            INSIDE.set(Boolean.TRUE);
            try {
                pluginId = PythonPluginsEngine.getInstance().pluginFromPythonStack();
            } catch (Throwable t) {
                pluginId = null;
            }
            if (pluginId == null) {
                INSIDE.remove();
                return null;
            }
            return pluginId;
        }
        INSIDE.set(Boolean.TRUE);
        return pluginId;
    }

    private static void leaveCheck() {
        INSIDE.remove();
    }

    static void seedThreadOrigin() {
        if (JAVA_STARTED.get() == null) {
            JAVA_STARTED.set(Boolean.FALSE);
        }
    }

    private static boolean calledFromNative() {
        Boolean javaStarted = JAVA_STARTED.get();
        if (Boolean.TRUE.equals(javaStarted)) {
            return false;
        }
        if (javaStarted == null) {
            JAVA_STARTED.set(Boolean.FALSE);
        }
        Thread thread = Thread.currentThread();
        if (thread.getClass() != Thread.class) {
            return false;
        }
        android.os.Looper main = android.os.Looper.getMainLooper();
        if (main != null && main.getThread() == thread) {
            JAVA_STARTED.set(Boolean.TRUE);
            return false;
        }
        StackTraceElement[] stack = thread.getStackTrace();
        for (StackTraceElement element : stack) {
            if (!isInfrastructureFrame(element)) {
                if (startedByJava(thread, stack)) {
                    JAVA_STARTED.set(Boolean.TRUE);
                }
                return false;
            }
        }
        return true;
    }

    private static boolean startedByJava(Thread thread, StackTraceElement[] stack) {
        long limit = javaThreadIdLimit;
        if (limit == 0 || thread.getId() >= limit || stack.length == 0) {
            return false;
        }
        StackTraceElement bottom = stack[stack.length - 1];
        return "java.lang.Thread".equals(bottom.getClassName()) && "run".equals(bottom.getMethodName());
    }

    private static boolean isInfrastructureFrame(StackTraceElement element) {
        String cls = element.getClassName();
        if (cls.equals("java.lang.Thread")) {
            return "getStackTrace".equals(element.getMethodName());
        }
        return cls.startsWith("dalvik.system.VMStack")
                || cls.startsWith("org.mzgram.plugins.PluginSinkGate")
                || cls.startsWith("org.mzgram.plugins.PluginRuntime")
                || cls.startsWith("org.mzgram.plugins.xposed.")
                || cls.startsWith("de.robv.android.xposed.")
                || cls.startsWith("LSPHooker_")
                || cls.startsWith("org.lsposed.")
                || cls.startsWith("io.github.libxposed.")
                || cls.startsWith("java.lang.reflect.")
                || cls.startsWith("java.lang.Runtime")
                || cls.startsWith("java.lang.ProcessBuilder")
                || cls.startsWith("java.lang.Class")
                || cls.startsWith("java.lang.System")
                || cls.startsWith("java.net.")
                || cls.startsWith("java.io.File")
                || cls.startsWith("android.database.sqlite.")
                || cls.startsWith("android.os.ParcelFileDescriptor")
                || cls.startsWith("android.system.Os")
                || cls.startsWith("android.app.ContextImpl")
                || cls.startsWith("android.content.ContextWrapper")
                || cls.startsWith("org.telegram.tgnet.ConnectionsManager")
                || cls.startsWith("org.telegram.messenger.SendMessagesHelper");
    }

    private static int hookExact(Class<?> owner, String methodName, XC_MethodHook hook,
                                Class<?>... parameterTypes) {
        try {
            Member target = owner.getDeclaredMethod(methodName, parameterTypes);
            org.mzgram.plugins.xposed.HookGate.prewarm(target);
            XposedBridge.hookMethod(target, hook);
            return 1;
        } catch (Throwable t) {
            FileLog.e("PluginSinkGate: hook failed for " + owner.getName() + "." + methodName, t);
            return 0;
        }
    }

    private static int hookAll(Class<?> owner, String methodName, XC_MethodHook hook) {
        List<Member> targets = new ArrayList<>();
        try {
            for (Method method : owner.getDeclaredMethods()) {
                if (method.getName().equals(methodName)) {
                    targets.add(method);
                }
            }
        } catch (Throwable t) {
            FileLog.e("PluginSinkGate: cannot enumerate " + owner.getName() + "." + methodName, t);
            return 0;
        }
        return hookMembers(targets, hook);
    }

    private static int hookPublic(Class<?> owner, String[] methodNames, XC_MethodHook hook) {
        List<Member> targets = new ArrayList<>();
        try {
            for (Method method : owner.getDeclaredMethods()) {
                int modifiers = method.getModifiers();
                if (java.lang.reflect.Modifier.isPublic(modifiers) && !java.lang.reflect.Modifier.isNative(modifiers)
                        && !method.isSynthetic() && java.util.Arrays.asList(methodNames).contains(method.getName())) {
                    targets.add(method);
                }
            }
        } catch (Throwable t) {
            FileLog.e("PluginSinkGate: cannot enumerate " + owner.getName(), t);
            return 0;
        }
        return hookMembers(targets, hook);
    }

    private static int hookMembers(List<Member> targets, XC_MethodHook hook) {
        int count = 0;
        for (Member target : targets) {
            try {
                org.mzgram.plugins.xposed.HookGate.prewarm(target);
                XposedBridge.hookMethod(target, hook);
                count++;
            } catch (Throwable t) {
                FileLog.e("PluginSinkGate: hook failed for " + target, t);
            }
        }
        return count;
    }

    private static void denySilently(String pluginId, String event, String category, String detail,
                                     String reason, XC_MethodHook.MethodHookParam param) {
        if (PluginPermissions.isUnsafeMode()) {
            PluginAuditJournal.record(pluginId, event, category, detail, true);
            return;
        }
        PluginAuditJournal.record(pluginId, event, category, detail, false);
        FileLog.w("PluginSinkGate: skipped " + event + " for plugin " + pluginId + " — " + reason);
        param.setResult(emptyResultFor(param));
    }

    private static Object emptyResultFor(XC_MethodHook.MethodHookParam param) {
        return zeroValueFor(param.method instanceof Method ? (Method) param.method : null);
    }

    private static void deny(String pluginId, String event, String category, String detail,
                             String reason, XC_MethodHook.MethodHookParam param) {
        if (PluginPermissions.isUnsafeMode()) {
            PluginAuditJournal.record(pluginId, event, category, detail, true);
            return;
        }
        // Checked here, on the rare deny path, so every gate lets the system WebView start
        // without a stack walk on each allowed call.
        if (isSystemWebViewStartup()) {
            PluginAuditJournal.record(pluginId, event, category, detail + " (system WebView)", true);
            return;
        }
        PluginAuditJournal.record(pluginId, event, category, detail, false, callerStack());
        FileLog.w("PluginSinkGate: denied " + event + " to plugin " + pluginId + " — " + reason);
        param.setThrowable(denialFor(event, category, pluginId, reason));
    }

    private static String callerStack() {
        StringBuilder sb = new StringBuilder();
        StackTraceElement[] stack = Thread.currentThread().getStackTrace();
        int printed = 0;
        for (StackTraceElement element : stack) {
            String cls = element.getClassName();
            if (cls.startsWith("java.lang.Thread") || cls.startsWith("org.mzgram.plugins.PluginSinkGate")
                    || cls.startsWith("org.mzgram.plugins.PluginAuditJournal")) {
                continue;
            }
            sb.append(element).append('\n');
            if (++printed >= 24) {
                break;
            }
        }
        return sb.toString();
    }

    private static Throwable denialFor(String event, String category, String pluginId, String reason) {
        String message = "plugin '" + pluginId + "' cannot " + event + ": " + reason;
        if ("reflection".equals(category) || "loadClass".equals(event) || "forName".equals(event)) {
            return new ClassNotFoundException(message);
        }
        if ("network".equals(category)) {
            return new java.net.ConnectException(message);
        }
        return new SecurityException(message);
    }

    private static boolean isGatedClassName(String name) {
        for (String denied : DENIED_CLASSES) {
            if (matchesClassName(name, denied)) {
                return true;
            }
        }
        for (String loader : CODE_LOADING_CLASSES) {
            if (matchesClassName(name, loader)) {
                return true;
            }
        }
        for (String raw : RAW_IO_CLASSES) {
            if (matchesClassName(name, raw)) {
                return true;
            }
        }
        for (String prefix : NETWORK_CLASSES) {
            if (matchesClassName(name, prefix)) {
                return true;
            }
        }
        return false;
    }

    static boolean isCodeLoader(String className) {
        for (String loader : CODE_LOADING_CLASSES) {
            if (matchesClassName(className, loader)) {
                return true;
            }
        }
        return false;
    }

    static boolean matchesClassName(String name, String pattern) {
        if (name == null || pattern == null) {
            return false;
        }
        return pattern.endsWith(".") ? name.startsWith(pattern) : name.equals(pattern);
    }

    private static String describe(XC_MethodHook.MethodHookParam param) {
        if (param.args == null || param.args.length == 0 || param.args[0] == null) {
            return "";
        }
        Object first = param.args[0];
        if (first instanceof Object[]) {
            Object[] array = (Object[]) first;
            return array.length == 0 ? "" : String.valueOf(array[0]);
        }
        return String.valueOf(first);
    }
}
