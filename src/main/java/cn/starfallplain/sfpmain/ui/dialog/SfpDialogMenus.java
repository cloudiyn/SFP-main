package cn.starfallplain.sfpmain.ui.dialog;

import cn.starfallplain.sfpmain.SfpMain;
import cn.starfallplain.sfpmain.config.ConfigManager;
import cn.starfallplain.sfpmain.config.Messages;
import cn.starfallplain.sfpmain.config.module.MenusConfig;
import cn.starfallplain.sfpmain.menu.MenuHolder;
import cn.starfallplain.sfpmain.menu.MenuManager;
import cn.starfallplain.sfpmain.teleport.TeleportManager;
import cn.starfallplain.sfpmain.teleport.TpaManager;
import cn.starfallplain.sfpmain.teleport.db.StoredLocation;
import org.bukkit.Bukkit;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 用 DialogEngine 渲染的弹窗菜单（2.17.0 起 dialogUI 的默认实现）。
 * <p>
 * 与旧实现（{@code ui.DialogMenu} / {@code ui.DialogTeleportList} / {@code ui.DialogTpaTarget}
 * 直接调 Paper Dialog API）的区别：
 * <ul>
 *   <li>界面结构与文案由 DialogEngine 的 YAML 格式描述，样式能力（标题、正文、按钮宽度、
 *       tooltip、物品图标正文、分页、条件显隐）由引擎提供，本插件不再手拼 {@code ActionButton}；</li>
 *   <li>动态数据（家 / 传送点 / 在线玩家）通过 {@code registerList} 注册成「列表」，
 *       分页交给引擎的 {@code for-each + per-page}，本插件不再自己算页码；</li>
 *   <li>点击走引擎的 {@code registerAction} 自定义动作标签，回调里再转交
 *       {@link MenuManager#runAction}，因此与箱子界面的动作语义**完全一致**。</li>
 * </ul>
 * 弹窗只注册一次（内容不随玩家变化）；随玩家变化的是列表数据与打开时带进去的会话变量。
 */
public final class SfpDialogMenus {

    /** 命名空间：注册 id 统一为 {@code sfp:xxx} */
    public static final String NAMESPACE = "sfp";

    /** 主菜单 */
    public static final String DIALOG_MAIN = NAMESPACE + ":main";
    /** 我的家 */
    public static final String DIALOG_HOMES = NAMESPACE + ":homes";
    /** 公共传送点 */
    public static final String DIALOG_WARPS = NAMESPACE + ":warps";
    /** 玩家传送：选择目标 */
    public static final String DIALOG_TPA = NAMESPACE + ":tpa";
    /** 玩家传送：选择方向 */
    public static final String DIALOG_TPA_DIRECTION = NAMESPACE + ":tpa-direction";
    /** 家：传送还是删除 */
    public static final String DIALOG_HOME_CHOICE = NAMESPACE + ":home-choice";

    /** 家列表数据源 */
    public static final String LIST_HOMES = "sfp_homes";
    /** 传送点列表数据源 */
    public static final String LIST_WARPS = "sfp_warps";
    /** 在线玩家列表数据源 */
    public static final String LIST_PLAYERS = "sfp_players";
    /** 自定义动作标签，YAML 里写成 {@code [sfp:action] 动作} */
    public static final String ACTION_TAG = NAMESPACE + ":action";

    /** 列表一页条目数（家 / 传送点） */
    private static final int PAGE_SIZE = 6;
    /** 玩家列表一页条目数 */
    private static final int PLAYER_PAGE_SIZE = 8;

    private final SfpMain plugin;
    private final DialogEngineBridge bridge;

    public SfpDialogMenus(SfpMain plugin, DialogEngineBridge bridge) {
        this.plugin = plugin;
        this.bridge = bridge;
    }

    // ==================== 注册 ====================

    /**
     * 注册全部弹窗、列表与动作。
     * <p>
     * 可重复调用（重载配置时先 {@link #unregister()} 再调用本方法），旧内容会被覆盖。
     */
    public void register() {
        bridge.registerDialog(DIALOG_MAIN, buildMain());
        bridge.registerDialog(DIALOG_HOMES, buildTeleportList(true));
        bridge.registerDialog(DIALOG_WARPS, buildTeleportList(false));
        bridge.registerDialog(DIALOG_TPA, buildTpa());
        bridge.registerDialog(DIALOG_TPA_DIRECTION, buildTpaDirection());
        bridge.registerDialog(DIALOG_HOME_CHOICE, buildHomeChoice());

        bridge.registerList(LIST_HOMES, this::homeRows);
        bridge.registerList(LIST_WARPS, this::warpRows);
        bridge.registerList(LIST_PLAYERS, this::playerRows);
        bridge.registerAction(ACTION_TAG, this::onAction);
    }

    /** 注销本插件注册的内容（关闭服务器 / 重载前调用） */
    public void unregister() {
        bridge.unregister();
    }

    // ==================== 打开 ====================

    /** 打开主菜单；返回 false 表示打开了别的界面或已提示失败（调用方不必再处理） */
    public boolean openMain(Player player) {
        if (!MenuManager.canOpen(plugin, player)) return false;
        return bridge.open(player, DIALOG_MAIN);
    }

    /** 打开「我的家」；没有家时按旧行为直接提示 */
    public boolean openHomes(Player player) {
        TeleportManager manager = plugin.getTeleportManager();
        if (manager == null) {
            player.sendMessage(plugin.getMessage("common.feature-disabled", "<red>该功能当前未启用。</red>"));
            return false;
        }
        if (manager.getHomeStore().listNames(player.getUniqueId()).isEmpty()) {
            player.sendMessage(plugin.getMessage("home.none", "<yellow>你还没有设置任何家。</yellow>"));
            // 已经处理完毕（只是没界面可开）：返回 true，避免调用方再退回 Paper 弹窗、把提示发两遍
            return true;
        }
        return bridge.open(player, DIALOG_HOMES);
    }

    /** 打开「传送点」；没有传送点时按旧行为直接提示 */
    public boolean openWarps(Player player) {
        TeleportManager manager = plugin.getTeleportManager();
        if (manager == null) {
            player.sendMessage(plugin.getMessage("common.feature-disabled", "<red>该功能当前未启用。</red>"));
            return false;
        }
        if (manager.getWarpStore().listNames().isEmpty()) {
            player.sendMessage(plugin.getMessage("warp.none", "<yellow>当前没有任何传送点。</yellow>"));
            // 同 openHomes：提示已发过，返回 true，避免调用方再退回 Paper 弹窗
            return true;
        }
        return bridge.open(player, DIALOG_WARPS);
    }

    /** 打开「玩家传送：选择目标」 */
    public boolean openTpa(Player player) {
        if (plugin.getTpaManager() == null) {
            player.sendMessage(plugin.getMessage("common.feature-disabled", "<red>该功能当前未启用。</red>"));
            return false;
        }
        return bridge.open(player, DIALOG_TPA);
    }

    // ==================== 弹窗定义 ====================

    /**
     * 主菜单：按钮完全由 {@code menus.yml} 决定，与箱子界面同源。
     * <p>
     * 没有可用按钮时返回 null —— 引擎注册 null 会直接抛异常，这里先挡掉。
     */
    private YamlConfiguration buildMain() {
        ConfigManager cm = plugin.getConfigManager();
        MenusConfig menus = cm.menu();
        List<MenusConfig.Button> visible = MenuManager.activeButtons(menus, cm);
        if (visible.isEmpty()) {
            plugin.getLogger().warning("menus.yml 里没有任何可见按钮，弹窗主菜单不会注册。");
            return null;
        }

        YamlConfiguration yaml = new YamlConfiguration();
        yaml.set("title", legacy(menus.getTitle()));
        yaml.set("columns", Math.max(1, Math.min(6, menus.getColumns())));

        List<Map<String, Object>> buttons = new ArrayList<>();
        for (MenusConfig.Button button : visible) {
            Map<String, Object> entry = new LinkedHashMap<>();
            entry.put("label", legacy(button.getName()));
            String tooltip = tooltipOf(button.getLore());
            if (tooltip != null) {
                entry.put("tooltip", tooltip);
            }
            entry.put("width", 200);
            if (button.getPermission() != null && !button.getPermission().isBlank()) {
                entry.put("permission", button.getPermission());
            }
            String action = MenuManager.resolveAction(button);
            if (action != null) {
                entry.put("actions", List.of(actionLine(action)));
            }
            buttons.add(entry);
        }
        yaml.set("buttons", buttons);
        return yaml;
    }

    /**
     * 家 / 传送点列表。
     *
     * @param home true = 家（点击后先问「传送/删除」），false = 传送点（点击直接传送）
     */
    private YamlConfiguration buildTeleportList(boolean home) {
        YamlConfiguration yaml = new YamlConfiguration();
        String title = home
                ? plugin.getRawMessage("home.title", "<!i><aqua>我的家</aqua> <gray>- 第 {page}/{pages} 页</gray>")
                : plugin.getRawMessage("warp.title", "<!i><light_purple>传送点</light_purple> <gray>- 第 {page}/{pages} 页</gray>");
        yaml.set("title", legacy(title));
        yaml.set("columns", 1);

        List<Map<String, Object>> buttons = new ArrayList<>();

        Map<String, Object> each = new LinkedHashMap<>();
        each.put("for-each", home ? LIST_HOMES : LIST_WARPS);
        each.put("per-page", PAGE_SIZE);
        each.put("label", rowify(plugin.getRawMessage("dialogui.entry-name", "<white>{name}</white>")));
        each.put("tooltip", rowify(plugin.getRawMessage("dialogui.entry-hover-location", "<gray>{location}</gray>")));
        each.put("width", 320);
        each.put("actions", List.of(actionLine(home ? "home-choice" : "warp-teleport")));
        buttons.add(each);

        buttons.add(navButton("prev", "{has_prev}", "[page] prev"));
        buttons.add(navButton("back", null, "[open] " + DIALOG_MAIN));
        buttons.add(navButton("next", "{has_next}", "[page] next"));
        yaml.set("buttons", buttons);
        return yaml;
    }

    /** 玩家传送：选择目标 */
    private YamlConfiguration buildTpa() {
        YamlConfiguration yaml = new YamlConfiguration();
        yaml.set("title", legacy(plugin.getRawMessage("tpa.gui-title",
                "<!i><aqua>选择传送目标</aqua> <gray>· 第 {page}/{pages} 页</gray>")));
        yaml.set("columns", 1);

        List<Map<String, Object>> buttons = new ArrayList<>();

        Map<String, Object> each = new LinkedHashMap<>();
        each.put("for-each", LIST_PLAYERS);
        each.put("per-page", PLAYER_PAGE_SIZE);
        each.put("label", rowify(plugin.getRawMessage("dialogui.entry-name", "<white>{name}</white>")));
        each.put("tooltip", rowify(plugin.getRawMessage("dialogui.tpa-entry-hover", "<gray>{world}</gray>")));
        each.put("width", 320);
        each.put("actions", List.of(actionLine("tpa-direction")));
        buttons.add(each);

        buttons.add(navButton("prev", "{has_prev}", "[page] prev"));
        buttons.add(navButton("back", null, "[open] " + DIALOG_MAIN));
        buttons.add(navButton("next", "{has_next}", "[page] next"));
        yaml.set("buttons", buttons);
        return yaml;
    }

    /** 玩家传送：选择方向（原版 confirmation 类型 = 两个按钮并排） */
    private YamlConfiguration buildTpaDirection() {
        YamlConfiguration yaml = new YamlConfiguration();
        yaml.set("type", "confirmation");
        yaml.set("title", legacy(plugin.getRawMessage("dialogui.tpa-direction-title",
                "<!i><aqua>玩家传送</aqua>")));
        yaml.set("body", List.of(legacy(plugin.getRawMessage("dialogui.tpa-direction-body",
                "<!i><yellow>{target}</yellow> <gray>—— 选择传送方向</gray>"))));
        yaml.set("confirm", button(plugin.getRawMessage("dialogui.tpa-to", "<!i><green>我传送到他身边</green>"),
                plugin.getRawMessage("dialogui.tpa-to-hover", "<!i><gray>等同 /tpa {name}</gray>"),
                actionLine("tpa-to")));
        yaml.set("cancel", button(plugin.getRawMessage("dialogui.tpa-here", "<!i><aqua>让他传送到我身边</aqua>"),
                plugin.getRawMessage("dialogui.tpa-here-hover", "<!i><gray>等同 /tpahere {name}</gray>"),
                actionLine("tpa-here")));
        return yaml;
    }

    /** 家：传送还是删除 */
    private YamlConfiguration buildHomeChoice() {
        YamlConfiguration yaml = new YamlConfiguration();
        yaml.set("type", "confirmation");
        yaml.set("title", legacy(plugin.getRawMessage("dialogui.home-action-title",
                "<!i><aqua>我的家</aqua>")));
        yaml.set("body", List.of(legacy(plugin.getRawMessage("dialogui.home-action-body",
                "<!i><yellow>{home}</yellow> <gray>—— 选择操作</gray>"))));
        yaml.set("confirm", button(plugin.getRawMessage("dialogui.home-teleport", "<!i><green>传送</green>"),
                plugin.getRawMessage("dialogui.home-teleport-hover", "<!i><gray>传送到这个家</gray>"),
                actionLine("home-teleport")));
        yaml.set("cancel", button(plugin.getRawMessage("dialogui.home-delete", "<!i><red>删除这个家</red>"),
                plugin.getRawMessage("dialogui.home-delete-hover", "<!i><gray>删除这个家</gray>"),
                actionLine("home-delete")));
        return yaml;
    }

    // ==================== 列表数据 ====================

    private List<Map<String, String>> homeRows(Player viewer) {
        TeleportManager manager = plugin.getTeleportManager();
        if (manager == null) return List.of();
        List<Map<String, String>> rows = new ArrayList<>();
        for (String name : manager.getHomeStore().listNames(viewer.getUniqueId())) {
            rows.add(locationRow(name, manager.getHomeStore().get(viewer.getUniqueId(), name)));
        }
        return rows;
    }

    private List<Map<String, String>> warpRows(Player viewer) {
        TeleportManager manager = plugin.getTeleportManager();
        if (manager == null) return List.of();
        List<Map<String, String>> rows = new ArrayList<>();
        for (String name : manager.getWarpStore().listNames()) {
            rows.add(locationRow(name, manager.getWarpStore().get(name)));
        }
        return rows;
    }

    private List<Map<String, String>> playerRows(Player viewer) {
        List<Map<String, String>> rows = new ArrayList<>();
        for (Player candidate : MenuManager.onlinePlayersIncludingBots(plugin)) {
            if (candidate.equals(viewer)) continue;
            Map<String, String> row = new LinkedHashMap<>();
            row.put("name", candidate.getName());
            row.put("world", candidate.getWorld().getName());
            row.put("info", candidate.getWorld().getName() + " · " + candidate.getPing() + "ms");
            rows.add(row);
        }
        return rows;
    }

    private Map<String, String> locationRow(String name, StoredLocation location) {
        String text = location != null ? location.describe() : "?";
        Map<String, String> row = new LinkedHashMap<>();
        row.put("name", name);
        row.put("loc", text);
        row.put("location", text);
        return row;
    }

    // ==================== 点击 ====================

    private void onAction(DialogClick click, String arg) {
        Player player = click.viewer();
        if (player == null || !player.isOnline()) return;
        String key = arg == null ? "" : arg.trim();
        if (key.isEmpty()) return;

        // 主菜单按钮：直接沿用箱子界面的动作串（act* / cmd:*），两种界面点下去结果必然一致
        if (key.startsWith(MenuHolder.CMD_PREFIX) || key.startsWith("act")) {
            click.close();
            MenuManager.runAction(plugin, player, key);
            return;
        }

        switch (key) {
            case "home-choice" -> {
                String name = click.row().get("name");
                if (name != null && !name.isBlank()) {
                    // 同时带 home 与 name：messages.yml 的 body 用 {name}，动作回调用 {home}
                    click.open(DIALOG_HOME_CHOICE, Map.of("home", name, "name", name));
                }
            }
            case "home-teleport" -> {
                String name = click.value("home");
                click.close();
                TeleportManager manager = plugin.getTeleportManager();
                if (manager != null && name != null && !name.isBlank()) {
                    manager.teleportHome(player, name);
                }
            }
            case "home-delete" -> {
                String name = click.value("home");
                click.close();
                TeleportManager manager = plugin.getTeleportManager();
                if (manager != null && name != null && !name.isBlank()) {
                    manager.deleteHome(player, name);
                }
            }
            case "warp-teleport" -> {
                String name = click.row().get("name");
                click.close();
                TeleportManager manager = plugin.getTeleportManager();
                if (manager != null && name != null && !name.isBlank()) {
                    manager.teleportWarp(player, name);
                }
            }
            case "tpa-direction" -> {
                String name = click.row().get("name");
                if (name != null && !name.isBlank()) {
                    // 同时带 target 与 name：messages.yml 的 body 用 {name}，动作回调用 {target}
                    click.open(DIALOG_TPA_DIRECTION, Map.of("target", name, "name", name));
                }
            }
            case "tpa-to" -> requestTpa(click, player, TpaManager.Type.TO);
            case "tpa-here" -> requestTpa(click, player, TpaManager.Type.HERE);
            default -> plugin.getLogger().warning("未知的弹窗动作：" + key);
        }
    }

    private void requestTpa(DialogClick click, Player player, TpaManager.Type type) {
        String name = click.value("target");
        click.close();
        TpaManager tpa = plugin.getTpaManager();
        if (tpa == null || name == null || name.isBlank()) return;
        Player target = findPlayer(name);
        if (target == null || target.equals(player)) {
            player.sendMessage(Messages.deserialize(plugin.getRawMessage("tpa.player-offline",
                    "<red>该玩家不在线。</red>").replace("{player}", name)));
            return;
        }
        tpa.request(player, target, type);
    }

    /** 按名字找玩家（假人不在 Bukkit 的在线列表里，必须走 BotManager） */
    private Player findPlayer(String name) {
        for (Player candidate : MenuManager.onlinePlayersIncludingBots(plugin)) {
            if (candidate.getName().equalsIgnoreCase(name)) return candidate;
        }
        return Bukkit.getPlayerExact(name);
    }

    // ==================== 小工具 ====================

    /** 动作行：{@code [sfp:action] 动作} */
    private static String actionLine(String action) {
        return "[" + ACTION_TAG + "] " + action;
    }

    /** 单个按钮（用于 confirmation 的 confirm / cancel） */
    private static Map<String, Object> button(String label, String tooltip, String action) {
        Map<String, Object> entry = new LinkedHashMap<>();
        entry.put("label", legacy(label));
        if (tooltip != null && !tooltip.isBlank()) {
            entry.put("tooltip", legacy(tooltip));
        }
        entry.put("actions", List.of(action));
        return entry;
    }

    /** 翻页 / 返回按钮（文案复用 messages.yml 的 teleport.prev / next 与 common.back-to-menu） */
    private Map<String, Object> navButton(String kind, String condition, String action) {
        String label = switch (kind) {
            case "prev" -> plugin.getRawMessage("teleport.prev", "<!i><yellow>上一页</yellow>");
            case "next" -> plugin.getRawMessage("teleport.next", "<!i><yellow>下一页</yellow>");
            default -> plugin.getRawMessage("common.back-to-menu", "<!i><yellow>返回主菜单</yellow>");
        };
        Map<String, Object> entry = new LinkedHashMap<>();
        entry.put("label", legacy(label));
        if (condition != null) {
            entry.put("if", condition);
        }
        entry.put("width", 140);
        entry.put("actions", List.of(action));
        return entry;
    }

    /**
     * 列表行占位符改写：messages.yml 里写的是 {@code {name}} / {@code {location}} / {@code {world}}，
     * 但在 DialogEngine 的 {@code for-each} 按钮里必须写成 {@code {row.xxx}} 才能取到当前行的值。
     */
    private static String rowify(String text) {
        if (text == null) return null;
        return legacy(text
                .replace("{name}", "{row.name}")
                .replace("{location}", "{row.location}")
                .replace("{world}", "{row.world}")
                .replace("{info}", "{row.info}"));
    }

    /** lore 多行合并成 tooltip（DialogEngine 的 tooltip 是单段文本） */
    private static String tooltipOf(List<String> lore) {
        if (lore == null || lore.isEmpty()) return null;
        return legacy(String.join("<newline>", lore));
    }

    /** 兼容 {@code &a} / {@code §a} 这类老式颜色码：DialogEngine 只吃 MiniMessage */
    private static String legacy(String text) {
        if (text == null) return null;
        String converted = cn.starfallplain.sfpmain.config.Messages.convertLegacy(text);
        return converted != null ? converted : text;
    }
}
