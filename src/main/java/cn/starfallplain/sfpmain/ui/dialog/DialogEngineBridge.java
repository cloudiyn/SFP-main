package cn.starfallplain.sfpmain.ui.dialog;

import org.bukkit.Bukkit;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;
import org.bukkit.plugin.java.JavaPlugin;

import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * DialogEngine（{@code ai.resourcepack.dialogs}）API 的反射桥。
 * <p>
 * <b>为什么不直接编译期依赖？</b> DialogEngine 是一个 1.7MB 的独立插件，本插件只用它几个接口。
 * 把它的 jar 放进仓库 / CI、或者引入一个不会被 shade 的 api 依赖，都会让构建多出一条
 * 「必须先有那个 jar」的硬约束；而用户的实际部署里它是可选插件（没装时要用回 Paper 自带的
 * Dialog 弹窗）。所以这里全部走反射，缺插件时 {@link #create} 直接返回 {@code null}，
 * 上层自动退回旧界面。
 * <p>
 * 反射面很小，就四类调用：
 * <ul>
 *   <li>{@code DialogEngine.api()} 拿引擎实例；</li>
 *   <li>{@code registerDialog / registerAction / registerList} 注册内容；</li>
 *   <li>{@code open / unregister / ids} 打开与注销；</li>
 *   <li>把引擎回调的 {@code ClickContext} 包装成 {@link DialogClick}。</li>
 * </ul>
 * 引擎侧所有方法都要求「在拥有该玩家的主线程」调用，本类不做线程切换，由调用方保证。
 */
public final class DialogEngineBridge {

    /** 自定义动作回调（对应 DialogEngine 的 {@code ActionHandler}） */
    @FunctionalInterface
    public interface ActionHandler {
        /**
         * @param click 点击上下文（玩家、按钮 id、所在行数据、会话变量）
         * @param arg   动作括号里的参数，占位符**已经**被引擎替换过
         */
        void handle(DialogClick click, String arg);
    }

    /** 自定义列表数据源（对应 DialogEngine 的 {@code ListProvider}） */
    @FunctionalInterface
    public interface RowsProvider {
        /**
         * @param viewer 正在看界面的玩家
         * @return 行数据；每行的键会以 {@code {row.键}} 的形式暴露给 YAML
         */
        List<Map<String, String>> rows(Player viewer);
    }

    /** 入口类（静态持有 API 实例的类） */
    private static final String ENTRY_CLASS = "ai.resourcepack.dialogs.api.DialogEngine";
    /** 引擎 API 接口 */
    private static final String API_INTERFACE = "ai.resourcepack.dialogs.api.DialogEngineAPI";
    /** 自定义动作回调接口 */
    private static final String ACTION_HANDLER_INTERFACE = "ai.resourcepack.dialogs.api.ActionHandler";
    /** 自定义列表接口 */
    private static final String LIST_PROVIDER_INTERFACE = "ai.resourcepack.dialogs.api.ListProvider";
    /** 点击上下文接口 */
    private static final String CLICK_CONTEXT_INTERFACE = "ai.resourcepack.dialogs.api.ClickContext";

    /** DialogEngine 的插件名（paper-plugin.yml 里声明的可选依赖名） */
    public static final String PLUGIN_NAME = "DialogEngine";

    private final JavaPlugin plugin;
    private final ClassLoader loader;
    private final Object api;

    private final Class<?> actionHandlerType;
    private final Class<?> listProviderType;

    private final Method mRegisterDialog;
    private final Method mRegisterAction;
    private final Method mRegisterList;
    private final Method mOpen;
    private final Method mOpenWithValues;
    private final Method mUnregister;
    private final Method mIds;

    private final Method mClickViewer;
    private final Method mClickButtonId;
    private final Method mClickRow;
    private final Method mClickGet;
    private final Method mClickValues;
    private final Method mClickOpen;
    private final Method mClickRefresh;
    private final Method mClickClose;

    private DialogEngineBridge(JavaPlugin plugin, ClassLoader loader, Object api,
                               Class<?> apiType, Class<?> actionHandlerType, Class<?> listProviderType,
                               Class<?> clickType) throws ReflectiveOperationException {
        this.plugin = plugin;
        this.loader = loader;
        this.api = api;
        this.actionHandlerType = actionHandlerType;
        this.listProviderType = listProviderType;

        this.mRegisterDialog = apiType.getMethod("registerDialog", Plugin.class, String.class,
                ConfigurationSection.class);
        this.mRegisterAction = apiType.getMethod("registerAction", Plugin.class, String.class,
                actionHandlerType);
        this.mRegisterList = apiType.getMethod("registerList", Plugin.class, String.class,
                listProviderType);
        this.mOpen = apiType.getMethod("open", Player.class, String.class);
        this.mOpenWithValues = apiType.getMethod("open", Player.class, String.class, Map.class);
        this.mUnregister = apiType.getMethod("unregister", Plugin.class);
        this.mIds = apiType.getMethod("ids");

        this.mClickViewer = clickType.getMethod("viewer");
        this.mClickButtonId = clickType.getMethod("buttonId");
        this.mClickRow = clickType.getMethod("row");
        this.mClickGet = clickType.getMethod("get", String.class);
        this.mClickValues = clickType.getMethod("values");
        this.mClickOpen = clickType.getMethod("open", String.class, Map.class);
        this.mClickRefresh = clickType.getMethod("refresh");
        this.mClickClose = clickType.getMethod("close");
    }

    /**
     * 尝试建立桥接。
     *
     * @return 插件未安装 / 未启用 / 反射失败时返回 {@code null}（调用方退回旧界面）
     */
    public static DialogEngineBridge create(JavaPlugin plugin) {
        Plugin dependency = Bukkit.getPluginManager().getPlugin(PLUGIN_NAME);
        if (dependency == null || !dependency.isEnabled()) {
            return null;
        }
        ClassLoader loader = dependency.getClass().getClassLoader();
        try {
            Class<?> entry = Class.forName(ENTRY_CLASS, true, loader);
            Object api = entry.getMethod("api").invoke(null);
            if (api == null) {
                return null;
            }
            Class<?> apiType = Class.forName(API_INTERFACE, false, loader);
            Class<?> actionType = Class.forName(ACTION_HANDLER_INTERFACE, false, loader);
            Class<?> listType = Class.forName(LIST_PROVIDER_INTERFACE, false, loader);
            Class<?> clickType = Class.forName(CLICK_CONTEXT_INTERFACE, false, loader);
            return new DialogEngineBridge(plugin, loader, api, apiType, actionType, listType, clickType);
        } catch (Throwable t) {
            plugin.getLogger().warning("检测到 DialogEngine，但无法使用它的 API，已回退到内置弹窗界面："
                    + t.getClass().getSimpleName() + ": " + t.getMessage());
            return null;
        }
    }

    // ==================== 注册 ====================

    /** 注册（或覆盖）一个弹窗。id 必须形如 {@code namespace:name}，且名字部分只能有小写字母数字与 {@code _ . - /} */
    public void registerDialog(String dialogId, ConfigurationSection definition) {
        try {
            mRegisterDialog.invoke(api, plugin, dialogId, definition);
        } catch (Throwable t) {
            plugin.getLogger().warning("注册弹窗 '" + dialogId + "' 失败：" + describe(t));
        }
    }

    /** 注册一个自定义动作标签，YAML 里写成 {@code [tag] 参数} */
    public void registerAction(String tag, ActionHandler handler) {
        Object proxy = Proxy.newProxyInstance(loader, new Class<?>[]{actionHandlerType},
                new ActionProxy(handler));
        try {
            mRegisterAction.invoke(api, plugin, tag, proxy);
        } catch (Throwable t) {
            plugin.getLogger().warning("注册弹窗动作 '" + tag + "' 失败：" + describe(t));
        }
    }

    /** 注册一个自定义列表，YAML 里用 {@code for-each: 名字} 引用 */
    public void registerList(String name, RowsProvider provider) {
        Object proxy = Proxy.newProxyInstance(loader, new Class<?>[]{listProviderType},
                new ListProxy(provider));
        try {
            mRegisterList.invoke(api, plugin, name, proxy);
        } catch (Throwable t) {
            plugin.getLogger().warning("注册弹窗列表 '" + name + "' 失败：" + describe(t));
        }
    }

    /** 注销本插件注册的全部内容（关闭 / 重载前调用） */
    public void unregister() {
        try {
            mUnregister.invoke(api, plugin);
        } catch (Throwable t) {
            plugin.getLogger().warning("注销 DialogEngine 内容失败：" + describe(t));
        }
    }

    /** 引擎当前已注册的全部弹窗 id */
    @SuppressWarnings("unchecked")
    public Set<String> ids() {
        try {
            Object result = mIds.invoke(api);
            return result instanceof Set<?> set ? (Set<String>) set : Collections.emptySet();
        } catch (Throwable t) {
            return Collections.emptySet();
        }
    }

    // ==================== 打开 ====================

    /** 打开弹窗（不带会话变量） */
    public boolean open(Player player, String dialogId) {
        try {
            Object result = mOpen.invoke(api, player, dialogId);
            return result instanceof Boolean b && b;
        } catch (Throwable t) {
            plugin.getLogger().warning("打开弹窗 '" + dialogId + "' 失败：" + describe(t));
            return false;
        }
    }

    /** 打开弹窗并写入会话变量（YAML 里用 {@code {键}} 读取） */
    public boolean open(Player player, String dialogId, Map<String, String> values) {
        try {
            Object result = mOpenWithValues.invoke(api, player, dialogId,
                    values == null ? Collections.emptyMap() : values);
            return result instanceof Boolean b && b;
        } catch (Throwable t) {
            plugin.getLogger().warning("打开弹窗 '" + dialogId + "' 失败：" + describe(t));
            return false;
        }
    }

    // ==================== 内部：回调代理 ====================

    /** {@code ActionHandler#run(ClickContext, String)} 的代理 */
    private final class ActionProxy implements InvocationHandler {
        private final ActionHandler handler;

        private ActionProxy(ActionHandler handler) {
            this.handler = handler;
        }

        @Override
        public Object invoke(Object proxy, Method method, Object[] args) {
            if ("run".equals(method.getName()) && args != null && args.length == 2) {
                DialogClick click = new ClickView((Object) args[0]);
                handler.handle(click, args[1] == null ? "" : args[1].toString());
                return null;
            }
            return fallback(method);
        }
    }

    /** {@code ListProvider#rows(Player, DialogContext)} 的代理 */
    private final class ListProxy implements InvocationHandler {
        private final RowsProvider provider;

        private ListProxy(RowsProvider provider) {
            this.provider = provider;
        }

        @Override
        public Object invoke(Object proxy, Method method, Object[] args) {
            if ("rows".equals(method.getName()) && args != null && args.length >= 1
                    && args[0] instanceof Player player) {
                List<Map<String, String>> rows = provider.rows(player);
                return rows != null ? rows : List.of();
            }
            return fallback(method);
        }
    }

    /** 未被覆写的方法（equals / hashCode / toString）给安全默认值 */
    private static Object fallback(Method method) {
        if ("equals".equals(method.getName())) return Boolean.FALSE;
        if ("hashCode".equals(method.getName())) return 0;
        if ("toString".equals(method.getName())) return "sfp-proxy";
        Class<?> type = method.getReturnType();
        if (type == boolean.class) return false;
        if (type == int.class) return 0;
        if (type == long.class) return 0L;
        if (type == double.class) return 0D;
        if (type == float.class) return 0F;
        if (type == short.class) return (short) 0;
        if (type == byte.class) return (byte) 0;
        if (type == char.class) return (char) 0;
        return null;
    }

    /** 把引擎的 {@code ClickContext} 包装成 {@link DialogClick} */
    private final class ClickView implements DialogClick {
        private final Object context;

        private ClickView(Object context) {
            this.context = context;
        }

        @Override
        public Player viewer() {
            return (Player) call(mClickViewer, new Object[0]);
        }

        @Override
        public String buttonId() {
            Object value = call(mClickButtonId, new Object[0]);
            return value == null ? "" : value.toString();
        }

        @Override
        @SuppressWarnings("unchecked")
        public Map<String, String> row() {
            Object value = call(mClickRow, new Object[0]);
            return value instanceof Map<?, ?> map ? (Map<String, String>) map : Map.of();
        }

        @Override
        public String value(String key) {
            Object value = call(mClickGet, new Object[]{key});
            return value == null ? null : value.toString();
        }

        @Override
        @SuppressWarnings("unchecked")
        public Map<String, String> values() {
            Object value = call(mClickValues, new Object[0]);
            return value instanceof Map<?, ?> map ? new LinkedHashMap<>((Map<String, String>) map) : Map.of();
        }

        @Override
        public void open(String dialogId, Map<String, String> extra) {
            call(mClickOpen, new Object[]{dialogId, extra == null ? Map.of() : extra});
        }

        @Override
        public void refresh() {
            call(mClickRefresh, new Object[0]);
        }

        @Override
        public void close() {
            call(mClickClose, new Object[0]);
        }

        private Object call(Method method, Object[] args) {
            try {
                return method.invoke(context, args);
            } catch (Throwable t) {
                plugin.getLogger().warning("弹窗回调执行失败：" + describe(t));
                return null;
            }
        }
    }

    /** 把反射异常的原因拼成一行，避免只看到 InvocationTargetException */
    private static String describe(Throwable t) {
        Throwable cause = t;
        while (cause.getCause() != null && cause.getCause() != cause) {
            cause = cause.getCause();
        }
        return cause.getClass().getSimpleName() + ": " + cause.getMessage();
    }
}
