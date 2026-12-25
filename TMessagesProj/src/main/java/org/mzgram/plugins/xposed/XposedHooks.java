package org.mzgram.plugins.xposed;

import android.content.Context;
import android.content.SharedPreferences;

import com.chaquo.python.PyObject;
import com.chaquo.python.Python;

import org.json.JSONArray;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.FileLog;

import java.lang.reflect.Member;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import org.mzgram.plugins.PluginsConstants;
import org.mzgram.plugins.PluginsController;
import org.mzgram.plugins.PluginsWatchdog;
import org.mzgram.plugins.ProcessExit;
import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XposedBridge;

public final class XposedHooks {

    /** unhook id -> Unhook. */
    private static final ConcurrentHashMap<String, XC_MethodHook.Unhook> UNHOOKS = new ConcurrentHashMap<>();
    private static final ConcurrentHashMap<String, String> HOOK_OWNERS = new ConcurrentHashMap<>();
    private static final ConcurrentHashMap<String, Set<String>> PLUGIN_HOOKS = new ConcurrentHashMap<>();

    private static volatile boolean initAttempted;
    private static volatile boolean initOk;
    private static volatile boolean bridgeReady;

    private XposedHooks() {
    }

    // ---------- init the hook library ----------

    public static boolean ensureReady() {
        return ensureInitialized();
    }

    public static boolean isReady() {
        return initAttempted && initOk;
    }

    public static int activeHookCount() {
        return UNHOOKS.size();
    }

    public static boolean isNativeHooksBroken() {
        SharedPreferences preferences = PluginsController.getInstance().getPreferences();
        return preferences != null
                && preferences.getBoolean(PluginsConstants.KEY_NATIVE_HOOKS_BROKEN, false);
    }

    public static void resetNativeHooksBroken() {
        if (org.mzgram.plugins.PluginSinkGate.refuseFromPlugin("resetNativeHooksBroken", false)) {
            return;
        }
        SharedPreferences preferences = PluginsController.getInstance().getPreferences();
        if (preferences != null) {
            preferences.edit()
                    .remove(PluginsConstants.KEY_NATIVE_HOOKS_BROKEN)
                    .remove(PluginsConstants.KEY_NATIVE_HOOKS_BROKEN_STAMP)
                    .remove(PluginsConstants.KEY_NATIVE_HOOKS_STRIKES)
                    .remove(PluginsConstants.KEY_NATIVE_HOOKS_PENDING)
                    .commit();
        }
    }

    private static final Set<String> UNAVAILABLE_NOTED = ConcurrentHashMap.newKeySet();

    private static void noteUnavailable(String pluginId) {
        if (pluginId == null || !UNAVAILABLE_NOTED.add(pluginId)) {
            return;
        }
        org.mzgram.plugins.PluginLog.append(pluginId, "E", isNativeHooksBroken()
                ? "hooks are off: the app crashed twice while starting the hook engine; "
                + "turn them back on in Plugins > Plugins Engine > Retry hooks and restart the app"
                : "hooks are unavailable: the hook engine failed to start, see the app log");
    }

    private static boolean ensureInitialized() {
        if (bridgeReady) {
            return initOk;
        }
        synchronized (XposedHooks.class) {
            if (!bridgeReady) {
                startLibrary(ApplicationLoader.applicationContext);
                if (initOk) {
                    HookGate.guardBridge();
                }
                bridgeReady = true;
            }
            return initOk;
        }
    }

    /**
     * Loads the hook library, once. It rewrites the class loading code of ART, and a thread that
     * loads a class at that moment takes the whole process down with it, so this belongs in
     * attachBaseContext, before the app has threads of its own. ApplicationLoader.applicationContext
     * is still null there: nothing here may touch FileLog in that case, see {@link #log}.
     */
    public static void startLibrary(Context context) {
        synchronized (XposedHooks.class) {
            if (initAttempted) {
                return;
            }
            initAttempted = true;
            final SharedPreferences preferences = context == null ? null
                    : context.getSharedPreferences(PluginsConstants.PREFS_NAME, Context.MODE_PRIVATE);
            if (preferences != null) {
                final long installStamp = installStamp(context);
                if (preferences.getBoolean(PluginsConstants.KEY_NATIVE_HOOKS_BROKEN, false)) {
                    if (preferences.getLong(PluginsConstants.KEY_NATIVE_HOOKS_BROKEN_STAMP, 0) == installStamp) {
                        log("native hooks disabled after an earlier process death", null);
                        return;
                    }
                    preferences.edit()
                            .remove(PluginsConstants.KEY_NATIVE_HOOKS_BROKEN)
                            .remove(PluginsConstants.KEY_NATIVE_HOOKS_BROKEN_STAMP)
                            .remove(PluginsConstants.KEY_NATIVE_HOOKS_STRIKES)
                            .commit();
                    log("app was reinstalled, retrying native hooks", null);
                }
                if (preferences.getBoolean(PluginsConstants.KEY_NATIVE_HOOKS_PENDING, false)
                        && !ProcessExit.wasHarmless(context, preferences.getLong(PluginsConstants.KEY_NATIVE_HOOKS_PENDING_SINCE, 0))) {
                    final int strikes = preferences.getInt(PluginsConstants.KEY_NATIVE_HOOKS_STRIKES, 0) + 1;
                    if (strikes >= 2) {
                        preferences.edit()
                                .remove(PluginsConstants.KEY_NATIVE_HOOKS_PENDING)
                                .remove(PluginsConstants.KEY_NATIVE_HOOKS_STRIKES)
                                .putBoolean(PluginsConstants.KEY_NATIVE_HOOKS_BROKEN, true)
                                .putLong(PluginsConstants.KEY_NATIVE_HOOKS_BROKEN_STAMP, installStamp)
                                .commit();
                        log("the hook library killed the process twice in a row, hooks are off", null);
                        return;
                    }
                    preferences.edit().putInt(PluginsConstants.KEY_NATIVE_HOOKS_STRIKES, strikes).commit();
                    log("process died during hook init last time, retrying", null);
                }
                preferences.edit()
                        .putBoolean(PluginsConstants.KEY_NATIVE_HOOKS_PENDING, true)
                        .putLong(PluginsConstants.KEY_NATIVE_HOOKS_PENDING_SINCE, System.currentTimeMillis())
                        .commit();
            }
            try {
                if (!XposedBridge.disableHiddenApiRestrictions()) {
                    log("disableHiddenApiRestrictions() returned false", null);
                }
                boolean profileSaverOff = XposedBridge.disableProfileSaver();
                log("disableProfileSaver() -> " + profileSaverOff, null);
                initOk = true;
            } catch (Throwable t) {
                initOk = false;
                log("hook library init failed, method hooks disabled", t);
            }
            if (preferences != null) {
                final SharedPreferences.Editor editor = preferences.edit().remove(PluginsConstants.KEY_NATIVE_HOOKS_PENDING);
                if (initOk) {
                    editor.remove(PluginsConstants.KEY_NATIVE_HOOKS_STRIKES);
                }
                editor.commit();
            }
        }
    }

    /** FileLog reads its settings through the application context and keeps what it saw first. */
    private static void log(String message, Throwable t) {
        if (ApplicationLoader.applicationContext == null) {
            android.util.Log.w("XposedHooks", message, t);
        } else if (t != null) {
            FileLog.e("XposedHooks: " + message, t);
        } else {
            FileLog.w("XposedHooks: " + message);
        }
    }

    private static long installStamp(Context context) {
        try {
            return context.getPackageManager().getPackageInfo(context.getPackageName(), 0).lastUpdateTime;
        } catch (Throwable t) {
            return 0;
        }
    }


    private static final String[] DENIED_HOOK_PREFIXES = {
            "org.telegram.ui.Wallet.",
            "org.telegram.tgnet.tl.TL_wallet",
            "org.telegram.tgnet.tl.TL_toncenter",
            "java.security.KeyStore",
            "android.security.keystore",
    };

    private static boolean deniedTarget(String pluginId, Class<?> clazz) {
        if (clazz == null) {
            return false;
        }
        final String name = clazz.getName();
        for (String prefix : DENIED_HOOK_PREFIXES) {
            if (name.startsWith(prefix)) {
                FileLog.e("XposedHooks: plugin " + pluginId + " may not hook " + name);
                return true;
            }
        }
        return false;
    }

    public static String hookMethod(String pluginId, Object member, PyObject handler,
                                    int priority, String filtersJson) {
        if (!ensureInitialized()) {
            noteUnavailable(pluginId);
            return null;
        }
        if (pluginId == null || handler == null || !(member instanceof Member)) {
            FileLog.e("XposedHooks.hookMethod: bad arguments (pluginId=" + pluginId
                    + ", member=" + member + ", handler=" + handler + ")");
            return null;
        }
        if (deniedTarget(pluginId, ((Member) member).getDeclaringClass())) {
            return null;
        }
        try {
            XC_MethodHook hook = createHook(pluginId, handler, priority, filtersJson);
            HookGate.prewarm((Member) member);
            XC_MethodHook.Unhook unhook = XposedBridge.hookMethod((Member) member, hook);
            return register(pluginId, unhook);
        } catch (Throwable t) {
            FileLog.e("XposedHooks.hookMethod failed for plugin " + pluginId, t);
            return null;
        }
    }

    public static String hookAllMethods(String pluginId, Object clazz, String methodName,
                                        PyObject handler, int priority, String filtersJson) {
        if (!ensureInitialized()) {
            noteUnavailable(pluginId);
            return "[]";
        }
        if (pluginId == null || handler == null || !(clazz instanceof Class)
                || methodName == null || methodName.isEmpty()) {
            FileLog.e("XposedHooks.hookAllMethods: bad arguments (pluginId=" + pluginId
                    + ", clazz=" + clazz + ", methodName=" + methodName + ")");
            return "[]";
        }
        if (deniedTarget(pluginId, (Class<?>) clazz)) {
            return "[]";
        }
        try {
            XC_MethodHook hook = createHook(pluginId, handler, priority, filtersJson);
            Class<?> target = declaringShimParent((Class<?>) clazz, methodName);
            HookGate.prewarmAllMethods(target, methodName);
            Set<XC_MethodHook.Unhook> unhooks =
                    XposedBridge.hookAllMethods(target, methodName, hook);
            return registerAll(pluginId, unhooks);
        } catch (Throwable t) {
            FileLog.e("XposedHooks.hookAllMethods failed for plugin " + pluginId, t);
            return "[]";
        }
    }

    private static boolean declares(Class<?> clazz, String methodName) {
        for (java.lang.reflect.Method method : clazz.getDeclaredMethods()) {
            if (method.getName().equals(methodName)) {
                return true;
            }
        }
        return false;
    }

    private static Class<?> declaringShimParent(Class<?> clazz, String methodName) {
        Class<?> current = clazz;
        while (current.getName().startsWith("com.mzgram.") && !declares(current, methodName)) {
            Class<?> parent = current.getSuperclass();
            if (parent == null || !parent.getName().startsWith("org.mzgram.") && !parent.getName().startsWith("com.mzgram.")) {
                return clazz;
            }
            current = parent;
        }
        return declares(current, methodName) ? current : clazz;
    }

    public static String hookAllConstructors(String pluginId, Object clazz, PyObject handler,
                                             int priority, String filtersJson) {
        if (!ensureInitialized()) {
            noteUnavailable(pluginId);
            return "[]";
        }
        if (pluginId == null || handler == null || !(clazz instanceof Class)) {
            FileLog.e("XposedHooks.hookAllConstructors: bad arguments (pluginId=" + pluginId
                    + ", clazz=" + clazz + ")");
            return "[]";
        }
        if (deniedTarget(pluginId, (Class<?>) clazz)) {
            return "[]";
        }
        try {
            XC_MethodHook hook = createHook(pluginId, handler, priority, filtersJson);
            HookGate.prewarmAllConstructors((Class<?>) clazz);
            Set<XC_MethodHook.Unhook> unhooks = XposedBridge.hookAllConstructors((Class<?>) clazz, hook);
            return registerAll(pluginId, unhooks);
        } catch (Throwable t) {
            FileLog.e("XposedHooks.hookAllConstructors failed for plugin " + pluginId, t);
            return "[]";
        }
    }

    private static XC_MethodHook createHook(String pluginId, PyObject handler,
                                            int priority, String filtersJson) {
        HookFilter.Parsed filters = HookFilter.parse(filtersJson);
        if (handler.containsKey("replace_hooked_method")) {
            return new PyMethodReplacement(pluginId, handler, priority, filters.before);
        }
        return new PyMethodHook(pluginId, handler, priority, filters.before, filters.after);
    }

    private static String register(String pluginId, XC_MethodHook.Unhook unhook) {
        Object callback = unhook.getCallback();
        if (callback instanceof PyMethodHook) {
            ((PyMethodHook) callback).addTarget(unhook.getHookedMethod());
        } else if (callback instanceof PyMethodReplacement) {
            ((PyMethodReplacement) callback).addTarget(unhook.getHookedMethod());
        }
        String id = UUID.randomUUID().toString();
        UNHOOKS.put(id, unhook);
        HOOK_OWNERS.put(id, pluginId);
        PLUGIN_HOOKS.computeIfAbsent(pluginId, k -> ConcurrentHashMap.newKeySet()).add(id);
        return id;
    }

    private static String registerAll(String pluginId, Set<XC_MethodHook.Unhook> unhooks) {
        JSONArray ids = new JSONArray();
        if (unhooks != null) {
            for (XC_MethodHook.Unhook unhook : unhooks) {
                ids.put(register(pluginId, unhook));
            }
        }
        return ids.toString();
    }

    public static String addPluginUnhook(String pluginId, XC_MethodHook.Unhook unhook) {
        if (pluginId == null || unhook == null) {
            return null;
        }
        for (Map.Entry<String, XC_MethodHook.Unhook> entry : UNHOOKS.entrySet()) {
            if (entry.getValue() == unhook) {
                return entry.getKey();
            }
        }
        return register(pluginId, unhook);
    }

    public static void removePluginUnhook(String pluginId, XC_MethodHook.Unhook unhook) {
        if (unhook == null) {
            return;
        }
        for (Map.Entry<String, XC_MethodHook.Unhook> entry : UNHOOKS.entrySet()) {
            if (entry.getValue() == unhook) {
                unhook(entry.getKey());
                return;
            }
        }
        try {
            unhook.unhook();
        } catch (Throwable t) {
            FileLog.e("XposedHooks.removePluginUnhook failed for " + pluginId, t);
        }
    }


    public static void unhook(String unhookId) {
        if (unhookId == null) {
            return;
        }
        XC_MethodHook.Unhook unhook = UNHOOKS.remove(unhookId);
        if (unhook != null) {
            try {
                unhook.unhook();
            } catch (Throwable t) {
                FileLog.e("XposedHooks.unhook failed for id " + unhookId, t);
            }
        }
        String owner = HOOK_OWNERS.remove(unhookId);
        if (owner != null) {
            Set<String> ids = PLUGIN_HOOKS.get(owner);
            if (ids != null) {
                ids.remove(unhookId);
            }
        }
    }

    public static void unhookAllForPlugin(String pluginId) {
        if (pluginId == null) {
            return;
        }
        Set<String> ids = PLUGIN_HOOKS.remove(pluginId);
        if (ids == null) {
            return;
        }
        for (String id : ids) {
            unhook(id);
        }
    }


    public static Object invokeOriginalMethod(Object member, Object thisObject, Object[] args) throws Exception {
        return XposedBridge.invokeOriginalMethod((Member) member, thisObject, args);
    }

    public static void deoptimizeMethod(Object member) {
        if (!ensureInitialized()) {
            return;
        }
        try {
            XposedBridge.deoptimizeMethod((Member) member);
        } catch (Throwable t) {
            FileLog.e("XposedHooks.deoptimizeMethod failed for " + member, t);
        }
    }

    public static Object allocateInstance(Object clazz) {
        if (!ensureInitialized()) {
            return null;
        }
        try {
            return XposedBridge.allocateInstance((Class<?>) clazz);
        } catch (Throwable t) {
            FileLog.e("XposedHooks.allocateInstance failed for " + clazz, t);
            return null;
        }
    }


    static PluginsWatchdog watchdog() {
        try {
            return PluginsController.getInstance().getWatchdog();
        } catch (Throwable t) {
            return null;
        }
    }

    static void reportError(String pluginId, Throwable t) {
        PluginsWatchdog watchdog = watchdog();
        if (watchdog != null) {
            try {
                watchdog.handlePluginError(pluginId, t);
                return;
            } catch (Throwable t2) {
                FileLog.e("XposedHooks: watchdog.handlePluginError failed", t2);
            }
        }
        FileLog.e("XposedHooks: plugin " + pluginId + " error", t);
    }

    private static volatile PyObject hookBridge;
    private static volatile boolean hookBridgeResolved;

    static PyObject bindHook(PyObject handler, String attr, int statId) {
        PyObject bridge = hookBridge();
        if (bridge == null) {
            return handler.containsKey(attr) ? handler.get(attr) : null;
        }
        return bridge.callAttr("bind_hook", handler, attr, statId);
    }

    private static PyObject hookBridge() {
        if (!hookBridgeResolved) {
            synchronized (XposedHooks.class) {
                if (!hookBridgeResolved) {
                    try {
                        hookBridge = Python.getInstance().getModule("base_plugin");
                    } catch (Throwable t) {
                        FileLog.e("XposedHooks: base_plugin bridge unavailable", t);
                        hookBridge = null;
                    }
                    hookBridgeResolved = true;
                }
            }
        }
        return hookBridge;
    }

    static final class PyResult {
        static final PyResult ERROR = new PyResult(false, null);

        final boolean ok;
        final PyObject value;

        private PyResult(boolean ok, PyObject value) {
            this.ok = ok;
            this.value = value;
        }

        static PyResult of(PyObject value) {
            return new PyResult(true, value);
        }
    }

    static PyResult callPython(String pluginId, PyObject callable,
                               XC_MethodHook.MethodHookParam param, HookStats stats) {
        if (org.telegram.ui.Wallet.WalletPluginFreeze.isFrozen()) {
            return PyResult.ERROR;
        }
        org.mzgram.plugins.PythonThreadState.onCall();
        PluginsWatchdog watchdog = watchdog();
        final boolean profiling = HookStats.enabled && stats != null;
        final boolean main = profiling && HookStats.isMainThread();
        final String blocker = main ? HookStats.findBlocker(watchdog) : null;
        final long start = profiling ? System.nanoTime() : 0L;
        boolean entered = false;
        String previousRuntime = org.mzgram.plugins.PluginRuntime.enter(pluginId);
        try {
            if (watchdog != null) {
                watchdog.notePluginEnter(pluginId);
                entered = true;
            }
            return PyResult.of(callable.call(param));
        } catch (Throwable t) {
            reportError(pluginId, t);
            return PyResult.ERROR;
        } finally {
            org.mzgram.plugins.PluginRuntime.exit(previousRuntime);
            if (entered) {
                try {
                    watchdog.notePluginExit(pluginId);
                } catch (Throwable ignored) {
                }
            }
            if (profiling) {
                stats.record(System.nanoTime() - start, main, blocker);
            }
        }
    }
}
