package cn.starfallplain.sfpmain.bot;

import org.bukkit.Material;

/**
 * 动作序列里的一步能做什么。
 * <p>
 * 动作序列是 2.16.8 新增的「可视化编辑」功能：玩家在箱子界面里一排排摆步骤，
 * 每一步是「某个动作 + 持续多少 tick + 一个整数参数」，由 {@link BotActions} 顺序执行。
 * 这里只描述步骤的类型与显示，具体执行见 {@code BotActions#runSequence}。
 * <p>
 * 为什么要有两种模式：
 * <ul>
 *   <li>{@link StepMode#CONTINUOUS}：这一步持续期间**反复**做同一个动作（攻击 / 挖掘 / 使用 / 移动 / 潜行 / 疾跑）；</li>
 *   <li>{@link StepMode#INSTANT}：进入这一步时**只做一次**（跳跃 / 主副手互换 / 切快捷栏 / 转向），
 *       然后按步长等待，方便用「跳一下 → 等一下」这种节奏。</li>
 * </ul>
 */
public enum BotStep {
    /** 持续攻击附近的怪物 / 动物（与 {@code /sfp player attack} 同一套目标选择） */
    ATTACK("attack", Material.IRON_SWORD, StepMode.CONTINUOUS, StepParam.NONE, 60),
    /** 持续挖掘视线命中的方块 */
    MINE("mine", Material.IRON_PICKAXE, StepMode.CONTINUOUS, StepParam.NONE, 60),
    /** 持续使用手持物品：喝药水 / 不祥之瓶 / 吃东西 / 放方块 / 开箱子都走原版右键 */
    USE("use", Material.GLASS_BOTTLE, StepMode.CONTINUOUS, StepParam.NONE, 40),
    /** 持续朝面朝方向走 */
    MOVE("move", Material.LEATHER_BOOTS, StepMode.CONTINUOUS, StepParam.NONE, 60),
    /** 持续潜行（这一步结束后自动站起来） */
    SNEAK("sneak", Material.SHIELD, StepMode.CONTINUOUS, StepParam.NONE, 40),
    /** 持续疾跑（这一步结束后自动取消） */
    SPRINT("sprint", Material.SUGAR, StepMode.CONTINUOUS, StepParam.NONE, 60),
    /** 跳一下 */
    JUMP("jump", Material.FEATHER, StepMode.INSTANT, StepParam.NONE, 20),
    /** 主副手互换（等价 F 键） */
    SWAP("swap", Material.LEVER, StepMode.INSTANT, StepParam.NONE, 20),
    /** 切到快捷栏第 N 格（参数 1~9） */
    HOLD("hold", Material.PAPER, StepMode.INSTANT, StepParam.HOTBAR, 20),
    /** 原地转向（参数为角度，正数右转） */
    TURN("turn", Material.COMPASS, StepMode.INSTANT, StepParam.DEGREES, 20),
    /** 单纯等待 */
    WAIT("wait", Material.CLOCK, StepMode.INSTANT, StepParam.NONE, 40);

    /** 步骤的执行方式 */
    public enum StepMode {
        /** 持续期间反复执行 */
        CONTINUOUS,
        /** 进入这一步时执行一次 */
        INSTANT
    }

    /** 步骤参数的语义 */
    public enum StepParam {
        /** 没有参数（参数恒为 0） */
        NONE,
        /** 快捷栏槽位 1~9 */
        HOTBAR,
        /** 转向角度（度，正数右转） */
        DEGREES
    }

    private final String key;
    private final Material icon;
    private final StepMode mode;
    private final StepParam param;
    private final int defaultTicks;

    BotStep(String key, Material icon, StepMode mode, StepParam param, int defaultTicks) {
        this.key = key;
        this.icon = icon;
        this.mode = mode;
        this.param = param;
        this.defaultTicks = defaultTicks;
    }

    /** 配置 / 存档里用的键（小写英文，与 messages.yml 的 {@code bot.sequence-step-<key>} 对应） */
    public String key() {
        return key;
    }

    /** 界面图标 */
    public Material icon() {
        return icon;
    }

    public StepMode mode() {
        return mode;
    }

    public StepParam param() {
        return param;
    }

    /** 新加这一步时的默认时长（tick） */
    public int defaultTicks() {
        return defaultTicks;
    }

    public boolean continuous() {
        return mode == StepMode.CONTINUOUS;
    }

    /** 按存档键查类型（未知返回 null，读档时跳过而不是整份失败） */
    public static BotStep byKey(String key) {
        if (key == null) return null;
        for (BotStep step : values()) {
            if (step.key.equalsIgnoreCase(key) || step.name().equalsIgnoreCase(key)) return step;
        }
        return null;
    }

    /** 新加这一步时的默认参数 */
    public int defaultParam() {
        return switch (param) {
            case HOTBAR -> 1;
            case DEGREES -> 90;
            case NONE -> 0;
        };
    }

    /** 参数的显示文案键；无参数时返回 null */
    public String paramDescriptionKey() {
        return switch (param) {
            case HOTBAR -> "bot.sequence-param-hotbar";
            case DEGREES -> "bot.sequence-param-degrees";
            case NONE -> null;
        };
    }
}
