package cn.starfallplain.sfpmain.bot;

import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;

/**
 * 动作序列编辑器（2.16.8）的容器标记。
 * <p>
 * 槽位内容由 {@link BotSequenceManager} 按假人当前的序列实时渲染；点击事件全部先取消，
 * 再由 manager 判断点到了哪一格。
 */
public final class BotSequenceHolder implements InventoryHolder {
    private final BotSequenceManager manager;
    private final BotManager.Bot bot;
    private Inventory inventory;

    BotSequenceHolder(BotSequenceManager manager, BotManager.Bot bot) {
        this.manager = manager;
        this.bot = bot;
    }

    void inventory(Inventory inventory) {
        this.inventory = inventory;
    }

    BotSequenceManager manager() {
        return manager;
    }

    BotManager.Bot bot() {
        return bot;
    }

    @Override
    public Inventory getInventory() {
        return inventory;
    }
}

/** 「添加步骤」类型选单的容器标记；点类型就把它追加到序列末尾。 */
final class BotStepMenuHolder implements InventoryHolder {
    private final BotSequenceManager manager;
    private final BotManager.Bot bot;
    private Inventory inventory;

    BotStepMenuHolder(BotSequenceManager manager, BotManager.Bot bot) {
        this.manager = manager;
        this.bot = bot;
    }

    void inventory(Inventory inventory) {
        this.inventory = inventory;
    }

    BotSequenceManager manager() {
        return manager;
    }

    BotManager.Bot bot() {
        return bot;
    }

    @Override
    public Inventory getInventory() {
        return inventory;
    }
}
