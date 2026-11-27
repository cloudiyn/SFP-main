package cn.starfallplain.sfpmain.bot;

/**
 * 动作序列里的一步：{@link BotStep 类型} + 持续 tick 数 + 一个整数参数。
 * <p>
 * 存档写在 {@code bots.yml} 的 {@code bots.<名字>.sequence} 里，每行一个字符串，
 * 格式 {@code 类型:时长:参数}（例如 {@code ATTACK:60:0} / {@code HOLD:20:3}）。
 * 这样做的好处是数据文件仍然是人可读的，改坏了只跳过那一行。
 *
 * @param type  步骤类型
 * @param ticks 持续 tick 数（最小 1，最大 {@link #MAX_TICKS}）
 * @param param 参数（快捷栏槽位 / 转向角度；没有参数的类型恒为 0）
 */
public record BotSequenceStep(BotStep type, int ticks, int param) {

    /** 单步最长 5 分钟，避免手误点出个几小时的步骤 */
    public static final int MAX_TICKS = 6000;
    /** 单步最短 1 tick（界面按 1 秒加减，所以正常不会出现这么短） */
    public static final int MIN_TICKS = 1;

    public BotSequenceStep {
        if (type == null) throw new IllegalArgumentException("type");
        ticks = Math.max(MIN_TICKS, Math.min(ticks, MAX_TICKS));
        param = switch (type.param()) {
            case NONE -> 0;
            case HOTBAR -> Math.max(1, Math.min(param, 9));
            case DEGREES -> Math.max(-3600, Math.min(param, 3600));
        };
    }

    /** 按类型创建默认参数、默认时长的一步 */
    public static BotSequenceStep of(BotStep type) {
        return new BotSequenceStep(type, type.defaultTicks(), type.defaultParam());
    }

    /** 时长（秒，保留一位小数） */
    public double seconds() {
        return Math.round(ticks / 2.0) / 10.0;
    }

    /** 改时长（界面加减 1 秒用） */
    public BotSequenceStep withTicks(int newTicks) {
        return new BotSequenceStep(type, newTicks, param);
    }

    /** 改参数（界面 Shift 点击改参数用） */
    public BotSequenceStep withParam(int newParam) {
        return new BotSequenceStep(type, ticks, newParam);
    }

    /** 序列化成一行的存档字符串 */
    public String serialize() {
        return type.name() + ":" + ticks + ":" + param;
    }

    /**
     * 解析一行存档；格式不对 / 类型未知时返回 null（读档时跳过该行）。
     */
    public static BotSequenceStep parse(String raw) {
        if (raw == null || raw.isBlank()) return null;
        String[] parts = raw.split(":");
        if (parts.length < 2) return null;
        BotStep type = BotStep.byKey(parts[0]);
        if (type == null) return null;
        try {
            int ticks = Integer.parseInt(parts[1].trim());
            int param = parts.length > 2 ? Integer.parseInt(parts[2].trim()) : type.defaultParam();
            return new BotSequenceStep(type, ticks, param);
        } catch (NumberFormatException e) {
            return null;
        }
    }
}
