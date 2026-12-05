package cn.starfallplain.sfpmain.config.module;

import cn.starfallplain.sfpmain.config.AbstractConfig;
import org.bukkit.Material;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 菜单配置（menus.yml，2.17.0 起的新格式）。
 * <p>
 * 与旧版 {@code menu.yml} 相比，新格式把「按钮 id → 功能」的两层间接绑定
 * （{@code bind.*-button}）取消了：每个按钮自带 {@code action} 字段，
 * 点一下做什么直接写在按钮里，少一层配置、少一处可能配错的地方。
 * <p>
 * 新格式的按钮字段：
 * <pre>
 *   enabled        是否显示
 *   icon           图标材质（Bukkit Material）；箱子界面做物品，弹窗界面做图标
 *   name           显示名（MiniMessage）
 *   lore           描述（MiniMessage 列表，可空；弹窗界面会合并成 tooltip）
 *   action         点击行为，见 {@link Action}
 *   permission     额外的查看权限（留空 = 不限制）
 *   slot           箱子界面的槽位（-1 = 只在弹窗界面出现）
 * </pre>
 * 旧格式（{@code menu.yml}）不做字段级迁移：检测到就直接删掉，
 * 由插件写出一份新格式的默认配置，避免半吊子配置留下暗坑。
 */
public final class MenusConfig extends AbstractConfig {

    /** 新配置文件名 */
    public static final String FILE_NAME = "menus.yml";
    /** 旧配置文件名（2.16.x 的 menu.yml） */
    public static final String LEGACY_FILE_NAME = "menu.yml";
    /** 当前配置格式版本 */
    public static final int FORMAT_VERSION = 2;

    /**
     * 按钮点击行为。
     * <p>
     * 内部动作用常量表示；执行外部命令用 {@link #COMMAND_PREFIX} + 命令（不含斜杠）。
     */
    public static final class Action {
        /** 返回上一位置 */
        public static final String BACK = "back";
        /** 打开家列表 */
        public static final String HOME = "home";
        /** 打开传送点列表 */
        public static final String WARP = "warp";
        /** 打开垃圾桶 */
        public static final String TRASHBIN = "trashbin";
        /** 打开玩家传送目标选择 */
        public static final String TPA = "tpa";
        /** 随机传送 */
        public static final String RTP = "rtp";
        /** 鞘翅兑换 */
        public static final String ELYTRA = "elytra";
        /** 切换弹窗 / 箱子界面 */
        public static final String TOGGLE_UI = "toggle-ui";
        /** 执行命令前缀，后面接命令（不含斜杠），例如 {@code command:dom} */
        public static final String COMMAND_PREFIX = "command:";

        private Action() {
        }

        /** 是否为「执行外部命令」型动作 */
        public static boolean isCommand(String action) {
            return action != null && action.startsWith(COMMAND_PREFIX);
        }

        /** 取出命令型动作里的命令文本（非命令型返回 null） */
        public static String commandOf(String action) {
            return isCommand(action) ? action.substring(COMMAND_PREFIX.length()).trim() : null;
        }
    }

    /**
     * 单个按钮定义。
     */
    public static final class Button {
        private final String id;
        private final boolean enabled;
        private final int slot;
        private final Material icon;
        private final String name;
        private final List<String> lore;
        private final String action;
        private final String permission;

        Button(String id, boolean enabled, int slot, Material icon,
               String name, List<String> lore, String action, String permission) {
            this.id = id;
            this.enabled = enabled;
            this.slot = slot;
            this.icon = icon;
            this.name = name;
            this.lore = lore;
            this.action = action;
            this.permission = permission;
        }

        public String getId() { return id; }

        public boolean isEnabled() { return enabled; }

        /** 箱子界面槽位；-1 表示只在弹窗界面出现 */
        public int getSlot() { return slot; }

        public Material getIcon() { return icon; }

        public String getName() { return name; }

        public List<String> getLore() { return lore; }

        /** 点击行为（Action 常量或 {@code command:xxx}；空串 = 纯展示） */
        public String getAction() { return action; }

        /** 额外查看权限（空 = 不限制） */
        public String getPermission() { return permission; }

        /** 该按钮是否可见（所属模块开关由 MenuManager 另行判断） */
        public boolean isVisible() {
            return enabled;
        }

        /** 是否为「点了有反应」的按钮 */
        public boolean hasAction() {
            return action != null && !action.isBlank();
        }
    }

    // 总开关
    private boolean enabled;
    // 标题
    private String title;
    // 弹窗界面列数
    private int columns;
    // 箱子界面行数
    private int rows;
    // 边框
    private boolean fillBorder;
    private List<Material> borderMaterials;

    // 按钮
    // 注意：这里**不要**写成 `= new LinkedHashMap<>()`。
    // Java 是在 super(...) 返回之后才执行子类字段初始化器的，而 onLoaded() 恰恰是从
    // AbstractConfig 的构造器里调用的 —— 那一刻本字段还是 null，会直接 NPE；
    // 即便绕开 NPE，初始化器随后也会把 onLoaded() 填好的内容覆盖成空表。
    // 因此改为在 onLoaded() 内部新建。
    private Map<String, Button> buttons;

    // 玩家头颅位置
    private boolean showPlayerHead;
    private int playerHeadSlot;

    // 菜单钟：把一个泥土放进合成格即可合成，手持右键打开菜单
    private boolean menuClockEnabled;
    private Material menuClockMaterial;
    private String menuClockName;
    private List<String> menuClockLore;
    private boolean menuClockGlint;
    private String menuClockTrigger;
    private boolean menuClockRecipeEnabled;
    private List<Material> menuClockIngredients;
    /** 玩家进服时提示「可以合成菜单钟」的消息（列表，逐行发送；空 = 不提示） */
    private List<String> menuClockJoinNotice;

    // 鞘翅兑换消耗
    private int elytraDiamondCost;
    private int elytraDebrisCost;

    // 权限
    private String openPermission;
    private String permissionMessage;

    public MenusConfig(JavaPlugin plugin) {
        super(plugin, FILE_NAME);
    }

    /**
     * 老格式检测与清理（2.17.0）。
     * <p>
     * ① 存在旧版 {@code menu.yml} → 直接删除；
     * ② {@code menus.yml} 的 {@code format} 小于当前版本 → 也删除，让插件重新写出默认配置。
     * <p>
     * 这一步必须在 {@link MenusConfig} 被构造**之前**调用。
     *
     * @return 是否发生了删除（用于日志措辞与自检）
     */
    public static boolean migrateLegacy(JavaPlugin plugin) {
        boolean changed = false;
        File dataFolder = plugin.getDataFolder();
        if (!dataFolder.exists() && !dataFolder.mkdirs()) {
            plugin.getLogger().warning("无法创建插件数据目录，旧菜单配置清理可能失败。");
        }
        File legacy = new File(dataFolder, LEGACY_FILE_NAME);
        if (legacy.isFile() && legacy.delete()) {
            changed = true;
            plugin.getLogger().info("检测到旧版菜单配置 " + LEGACY_FILE_NAME
                    + "（2.16.x 格式），已删除；菜单配置改用 " + FILE_NAME + "（格式 " + FORMAT_VERSION + "）。");
        }
        File current = new File(dataFolder, FILE_NAME);
        if (current.isFile()) {
            int format = YamlConfiguration.loadConfiguration(current).getInt("format", 1);
            if (format < FORMAT_VERSION && current.delete()) {
                changed = true;
                plugin.getLogger().info("检测到旧格式的 " + FILE_NAME + "（format: " + format
                        + "），已删除；将重新生成格式 " + FORMAT_VERSION + " 的默认配置。");
            }
        }
        return changed;
    }

    @Override
    protected void onLoaded() {
        enabled = getBoolean("enabled", true);
        title = getString("title", "<rainbow><b><i>星落平原 菜单</i></b></rainbow>");
        columns = Math.max(1, Math.min(6, getInt("columns", 3)));
        rows = Math.max(1, Math.min(6, getInt("rows", 5)));
        fillBorder = getBoolean("border.fill", true);
        borderMaterials = readMaterials("border.materials");
        if (borderMaterials.isEmpty()) {
            borderMaterials = List.of(Material.GRAY_STAINED_GLASS_PANE);
        }

        showPlayerHead = getBoolean("player-head.enabled", true);
        playerHeadSlot = getInt("player-head.slot", 4);

        // 菜单钟
        menuClockEnabled = getBoolean("menu-clock.enabled", true);
        menuClockMaterial = readMaterial("menu-clock.material", Material.CLOCK);
        menuClockName = getString("menu-clock.name", "<!i><rainbow>星落平原 菜单钟</rainbow>");
        menuClockLore = getStringList("menu-clock.lore");
        if (menuClockLore.isEmpty()) {
            menuClockLore = List.of("<!i><gray>右键打开星落平原菜单</gray>");
        }
        menuClockGlint = getBoolean("menu-clock.glint", true);
        menuClockTrigger = getString("menu-clock.trigger", "both").trim().toLowerCase();
        menuClockRecipeEnabled = getBoolean("menu-clock.recipe.enabled", true);
        menuClockIngredients = readMaterials("menu-clock.recipe.ingredients");
        if (menuClockIngredients.isEmpty()) {
            // 默认「一个泥土」：材质缺失或全部无效时兜底
            menuClockIngredients = List.of(Material.DIRT);
        }
        // 进服提示（列表；空的列表表示不提示）
        menuClockJoinNotice = getStringList("menu-clock.join-notice");
        if (menuClockJoinNotice.isEmpty()) {
            menuClockJoinNotice = List.of(
                    "<!i><gray>把</gray><white>泥土</white><gray>放进合成格，就能合成</gray>"
                            + "<rainbow>菜单钟</rainbow><gray>，手持右键即可打开菜单。</gray>");
        }

        // 兑换代价（2.10.2 起支持「钻石 或 下界残骸」二选一）：
        // 两个都填则优先扣钻石，钻石不够再试残骸；填 0 表示不接受该材料。
        int legacyCost = getInt("elytra-exchange.cost", 0);
        elytraDiamondCost = Math.max(0, getInt("elytra-exchange.diamond-cost", legacyCost > 0 ? legacyCost : 64));
        elytraDebrisCost = Math.max(0, getInt("elytra-exchange.debris-cost", 8));

        openPermission = getString("open-permission", "sfpmenu.player");
        permissionMessage = getString("permission-message", "你没有权限使用此命令");

        // 每次加载都重建：既规避构造期的字段初始化顺序问题（见字段声明处注释），
        // 也保证 reload 时不残留上一次的按钮
        buttons = new LinkedHashMap<>();
        var section = raw().getConfigurationSection(normalize("buttons"));
        if (section != null) {
            for (String id : section.getKeys(false)) {
                String base = normalize("buttons") + "." + id;
                boolean btnEnabled = getBoolean(base + ".enabled", true);
                int slot = getInt(base + ".slot", -1);
                Material icon = readMaterial(base + ".icon", Material.STONE);
                String name = getString(base + ".name", id);
                List<String> lore = getStringList(base + ".lore");
                String action = getString(base + ".action", "").trim();
                String permission = getString(base + ".permission", "").trim();
                buttons.put(id, new Button(id, btnEnabled, slot, icon, name, lore, action, permission));
            }
        }
    }

    private Material readMaterial(String path, Material def) {
        String raw = getString(path, def.name());
        Material material = Material.matchMaterial(raw.trim());
        if (material == null) {
            plugin.getLogger().warning(FILE_NAME + " 中无效的材质 '" + raw + "'（" + path + "），已回退为 " + def.name());
            return def;
        }
        return material;
    }

    private List<Material> readMaterials(String path) {
        List<Material> list = new ArrayList<>();
        for (String raw : getStringList(path)) {
            Material material = Material.matchMaterial(raw.trim());
            if (material != null) {
                list.add(material);
            } else {
                plugin.getLogger().warning(FILE_NAME + " 中无效的材质 '" + raw + "'（" + path + "）已跳过");
            }
        }
        return list;
    }

    public boolean isEnabled() { return enabled; }

    public String getTitle() { return title; }

    /** 弹窗界面的列数 */
    public int getColumns() { return columns; }

    public int getRows() { return rows; }

    public int getSize() { return rows * 9; }

    public boolean isFillBorder() { return fillBorder; }

    public List<Material> getBorderMaterials() { return borderMaterials; }

    public Map<String, Button> getButtons() { return buttons; }

    public Button getButton(String id) {
        return id == null ? null : buttons.get(id);
    }

    /** 两种材料都没配（都填 0）时按钮点了没反应，这里给个兜底：至少要能兑换一次 */
    public boolean isElytraExchangeUsable() {
        return elytraDiamondCost > 0 || elytraDebrisCost > 0;
    }

    public int getElytraDiamondCost() { return elytraDiamondCost; }

    public int getElytraDebrisCost() { return elytraDebrisCost; }

    public boolean isShowPlayerHead() { return showPlayerHead; }

    public int getPlayerHeadSlot() { return playerHeadSlot; }

    public boolean isMenuClockEnabled() { return menuClockEnabled; }

    public Material getMenuClockMaterial() { return menuClockMaterial; }

    public String getMenuClockName() { return menuClockName; }

    public List<String> getMenuClockLore() { return menuClockLore; }

    public boolean isMenuClockGlint() { return menuClockGlint; }

    /** 触发方式：both=看向方块与空气都触发；air=只在不看向方块时触发（不拦截方块交互） */
    public String getMenuClockTrigger() { return menuClockTrigger; }

    public boolean isMenuClockRecipeEnabled() { return menuClockRecipeEnabled; }

    public List<Material> getMenuClockIngredients() { return menuClockIngredients; }

    /** 进服提示（可多行）；空列表表示不提示 */
    public List<String> getMenuClockJoinNotice() { return menuClockJoinNotice; }

    public String getOpenPermission() { return openPermission; }

    public String getPermissionMessage() { return permissionMessage; }
}
