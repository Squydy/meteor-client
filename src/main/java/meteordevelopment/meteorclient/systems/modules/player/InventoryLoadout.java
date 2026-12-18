/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 */

package meteordevelopment.meteorclient.systems.modules.player;

import meteordevelopment.meteorclient.MeteorClient;
import meteordevelopment.meteorclient.events.meteor.KeyInputEvent;
import meteordevelopment.meteorclient.events.meteor.MouseClickEvent;
import meteordevelopment.meteorclient.events.packets.InventoryEvent;
import meteordevelopment.meteorclient.gui.GuiTheme;
import meteordevelopment.meteorclient.gui.widgets.WWidget;
import meteordevelopment.meteorclient.gui.widgets.containers.WHorizontalList;
import meteordevelopment.meteorclient.gui.widgets.pressable.WButton;
import meteordevelopment.meteorclient.mixininterface.ISlot;
import meteordevelopment.meteorclient.settings.*;
import meteordevelopment.meteorclient.systems.modules.Categories;
import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.meteorclient.utils.Utils;
import meteordevelopment.meteorclient.utils.misc.Keybind;
import meteordevelopment.meteorclient.utils.misc.input.KeyAction;
import meteordevelopment.meteorclient.utils.network.MeteorExecutor;
import meteordevelopment.meteorclient.utils.player.InvUtils;
import meteordevelopment.meteorclient.utils.player.SlotUtils;
import meteordevelopment.meteorclient.utils.render.DisplayItemUtils;
import meteordevelopment.orbit.EventHandler;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.CraftingMenu;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.Arrays;
import java.util.concurrent.ThreadLocalRandom;

public class InventoryLoadout extends Module {
    private final SettingGroup sgGeneral = settings.getDefaultGroup();
    private final SettingGroup sgFill = settings.createGroup("Fill");
    private final SettingGroup sgLock = settings.createGroup("Lock");

    private final Setting<Keybind> saveBind = sgGeneral.add(new KeybindSetting.Builder()
        .name("save-bind")
        .description("Key to save your current inventory as the loadout.")
        .defaultValue(Keybind.none())
        .build()
    );

    private final Setting<Keybind> clearBind = sgGeneral.add(new KeybindSetting.Builder()
        .name("clear-bind")
        .description("Key to clear the saved loadout.")
        .defaultValue(Keybind.none())
        .build()
    );

    private final Setting<Boolean> hotbarOnly = sgGeneral.add(new BoolSetting.Builder()
        .name("hotbar-only")
        .description("Only save and lock hotbar slots.")
        .defaultValue(false)
        .build()
    );

    private final Setting<Boolean> matchComponents = sgGeneral.add(new BoolSetting.Builder()
        .name("match-components")
        .description("Require item components (enchants, custom data, etc.) to match the saved loadout.")
        .defaultValue(false)
        .build()
    );

    private final Setting<Boolean> disableCraftingTable = sgGeneral.add(new BoolSetting.Builder()
        .name("disable-crafting-table")
        .description("Disables loadout fill and slot locking on crafting table screens.")
        .defaultValue(true)
        .build()
    );

    private final Setting<Boolean> autoFill = sgFill.add(new BoolSetting.Builder()
        .name("auto-fill")
        .description("Automatically fill loadout slots when you open a container.")
        .defaultValue(true)
        .build()
    );

    private final Setting<Boolean> interceptSteal = sgFill.add(new BoolSetting.Builder()
        .name("intercept-steal")
        .description("Shift-clicking items in a container only fills matching loadout slots up to the saved amounts.")
        .defaultValue(true)
        .build()
    );

    private final Setting<Integer> delay = sgFill.add(new IntSetting.Builder()
        .name("delay")
        .description("Minimum delay between moving stacks in milliseconds.")
        .defaultValue(20)
        .sliderMax(1000)
        .build()
    );

    private final Setting<Integer> randomDelay = sgFill.add(new IntSetting.Builder()
        .name("random")
        .description("Randomly adds a delay of up to the specified time in milliseconds.")
        .defaultValue(20)
        .min(0)
        .sliderMax(1000)
        .build()
    );

    private final Setting<Boolean> lockSlots = sgLock.add(new BoolSetting.Builder()
        .name("lock-slots")
        .description("Only allow items that match the loadout into locked slots.")
        .defaultValue(true)
        .build()
    );

    private final Setting<Boolean> showButtons = sgFill.add(new BoolSetting.Builder()
        .name("buttons")
        .description("Show a Fill Loadout button in container screens.")
        .defaultValue(true)
        .build()
    );

    private final ItemStack[] loadout = new ItemStack[36];
    private boolean hasLoadout;
    private boolean filling;
    /** True when loadout stacks were created before item components were bound. */
    private boolean rematerializeLoadout;

    public InventoryLoadout() {
        super(Categories.Player, "inventory-loadout", "Saves an inventory layout and only allows matching items into those slots.");
        Arrays.fill(loadout, ItemStack.EMPTY);
    }

    @Override
    public WWidget getWidget(GuiTheme theme) {
        WHorizontalList list = theme.horizontalList();

        WButton save = list.add(theme.button("Save")).expandX().widget();
        save.action = this::saveLoadout;

        WButton clear = list.add(theme.button("Clear")).expandX().widget();
        clear.action = this::clearLoadout;

        return list;
    }

    @Override
    public String getInfoString() {
        if (!hasLoadout) return null;

        int count = 0;
        for (ItemStack stack : loadout) {
            if (!stack.isEmpty()) count++;
        }
        return Integer.toString(count);
    }

    public void saveLoadout() {
        if (!Utils.canUpdate()) {
            error("Join a world to save a loadout.");
            return;
        }

        Arrays.fill(loadout, ItemStack.EMPTY);

        int end = hotbarOnly.get() ? 9 : 36;
        for (int i = 0; i < end; i++) {
            ItemStack stack = mc.player.getInventory().getItem(i);
            loadout[i] = stack.isEmpty() ? ItemStack.EMPTY : stack.copy();
        }

        hasLoadout = true;
        rematerializeLoadout = false;
        info("Saved loadout (%s slots).", getInfoString());
    }

    public void clearLoadout() {
        Arrays.fill(loadout, ItemStack.EMPTY);
        hasLoadout = false;
        rematerializeLoadout = false;
        info("Cleared loadout.");
    }

    public boolean hasLoadout() {
        return hasLoadout;
    }

    public boolean showButtons() {
        return isActive() && hasLoadout && showButtons.get();
    }

    public boolean canFill(AbstractContainerMenu handler) {
        if (!hasLoadout || handler instanceof InventoryMenu || isDisabledScreen(handler)) return false;
        return getContainerEnd(handler) > 0;
    }

    private boolean isDisabledScreen(AbstractContainerMenu handler) {
        return disableCraftingTable.get() && handler instanceof CraftingMenu;
    }

    private int getContainerEnd(AbstractContainerMenu handler) {
        int playerStart = -1;
        for (Slot slot : handler.slots) {
            if (slot.container instanceof Inventory) {
                playerStart = ((ISlot) slot).meteor$getSlot();
                break;
            }
        }
        return playerStart < 0 ? 0 : playerStart;
    }

    @EventHandler
    private void onKey(KeyInputEvent event) {
        if (event.action != KeyAction.Press) return;

        if (saveBind.get().matches(event.input)) saveLoadout();
        else if (clearBind.get().matches(event.input)) clearLoadout();
    }

    @EventHandler
    private void onMouseClick(MouseClickEvent event) {
        if (event.action != KeyAction.Press) return;

        if (saveBind.get().matches(event.input)) saveLoadout();
        else if (clearBind.get().matches(event.input)) clearLoadout();
    }

    @EventHandler
    private void onInventory(InventoryEvent event) {
        if (!autoFill.get() || !hasLoadout || !Utils.canUpdate()) return;

        AbstractContainerMenu handler = mc.player.containerMenu;
        if (event.packet.containerId() != handler.containerId || !canFill(handler)) return;

        fill(handler);
    }

    public void fill(AbstractContainerMenu handler) {
        if (!hasLoadout || filling) return;
        ensureLoadoutMaterialized();

        MeteorExecutor.execute(() -> {
            filling = true;
            try {
                fillLoadout(handler, -1);
            } finally {
                filling = false;
            }
        });
    }

    /**
     * @param sourceSlotId specific container slot to pull from, or -1 for every container slot
     */
    private void fillLoadout(AbstractContainerMenu handler, int sourceSlotId) {
        ensureLoadoutMaterialized();

        int containerEnd = getContainerEnd(handler);
        if (containerEnd <= 0) return;

        int end = hotbarOnly.get() ? 9 : 36;

        for (int invSlot = 0; invSlot < end; invSlot++) {
            ItemStack saved = loadout[invSlot];
            if (saved.isEmpty()) continue;

            int needed = getNeeded(invSlot, saved);
            if (needed <= 0) continue;

            int from = sourceSlotId >= 0 ? sourceSlotId : 0;
            int to = sourceSlotId >= 0 ? sourceSlotId + 1 : containerEnd;

            for (int slotId = from; slotId < to; slotId++) {
                if (mc.gui.screen() == null || !Utils.canUpdate()) return;
                if (handler.containerId != mc.player.containerMenu.containerId) return;

                ItemStack stack = handler.getSlot(slotId).getItem();
                if (stack.isEmpty() || !matches(saved, stack)) continue;

                int take = Math.min(needed, stack.getCount());
                if (take <= 0) continue;

                sleep();
                if (mc.gui.screen() == null || !Utils.canUpdate()) return;

                transferExact(handler, slotId, invSlot, take);

                needed = getNeeded(invSlot, saved);
                if (needed <= 0) break;
            }
        }
    }

    private int getNeeded(int invSlot, ItemStack saved) {
        ItemStack current = mc.player.getInventory().getItem(invSlot);
        if (current.isEmpty()) return saved.getCount();
        if (!matches(saved, current)) return 0;
        return Math.max(0, saved.getCount() - current.getCount());
    }

    private void transferExact(AbstractContainerMenu handler, int fromId, int toIndex, int amount) {
        InvUtils.dropHand();

        ItemStack source = handler.getSlot(fromId).getItem();
        if (source.isEmpty() || amount <= 0) return;

        int toId = SlotUtils.indexToId(toIndex);
        if (toId == -1) return;

        if (amount >= source.getCount()) {
            InvUtils.move().fromId(fromId).toId(toId);
            return;
        }

        // Pick up the whole stack, place `amount` items one-by-one, return the rest
        mc.gameMode.handleContainerInput(handler.containerId, fromId, 0, ContainerInput.PICKUP, mc.player);

        for (int i = 0; i < amount; i++) {
            if (mc.player.containerMenu.getCarried().isEmpty()) break;
            mc.gameMode.handleContainerInput(handler.containerId, toId, 1, ContainerInput.PICKUP, mc.player);
        }

        if (!mc.player.containerMenu.getCarried().isEmpty()) {
            mc.gameMode.handleContainerInput(handler.containerId, fromId, 0, ContainerInput.PICKUP, mc.player);
        }
    }

    private void sleep() {
        int sleep = delay.get() + (randomDelay.get() > 0 ? ThreadLocalRandom.current().nextInt(0, randomDelay.get()) : 0);
        if (sleep <= 0) return;

        try {
            Thread.sleep(sleep);
        } catch (InterruptedException e) {
            MeteorClient.LOG.error("Inventory loadout fill interrupted", e);
        }
    }

    /**
     * @return true if the click should be cancelled
     */
    public boolean handleClick(int containerId, int slotId, int button, ContainerInput containerInput) {
        if (!isActive() || !hasLoadout || filling) return false;
        if (mc.player == null || mc.player.containerMenu.containerId != containerId) return false;
        if (slotId < 0) return false;
        ensureLoadoutMaterialized();

        AbstractContainerMenu handler = mc.player.containerMenu;
        if (isDisabledScreen(handler) || slotId >= handler.slots.size()) return false;

        Slot slot = handler.getSlot(slotId);

        // Shift-click from container: only fill matching loadout slots up to saved amounts
        if (interceptSteal.get() && containerInput == ContainerInput.QUICK_MOVE && !(slot.container instanceof Inventory)) {
            if (!canFill(handler) || slot.getItem().isEmpty()) return false;

            ItemStack clicked = slot.getItem();
            if (!needsItem(clicked)) return false;

            int clickedId = slotId;
            MeteorExecutor.execute(() -> {
                filling = true;
                try {
                    fillLoadout(handler, clickedId);
                } finally {
                    filling = false;
                }
            });
            return true;
        }

        if (!lockSlots.get()) return false;
        if (!(slot.container instanceof Inventory)) return false;

        int invIndex = ((ISlot) slot).meteor$getIndex();
        if (invIndex < 0 || invIndex >= loadout.length) return false;
        if (hotbarOnly.get() && invIndex >= 9) return false;

        ItemStack saved = loadout[invIndex];
        if (saved.isEmpty()) return false;

        ItemStack cursor = handler.getCarried();

        return switch (containerInput) {
            case PICKUP -> {
                // Picking items out of the slot is always allowed
                if (cursor.isEmpty()) yield false;
                // Placing / swapping into a locked slot requires a matching item
                yield !matches(saved, cursor);
            }
            case SWAP -> {
                ItemStack hotbarStack = mc.player.getInventory().getItem(button);
                // Swapping a non-matching hotbar item into this locked slot
                yield !hotbarStack.isEmpty() && !matches(saved, hotbarStack);
            }
            default -> false;
        };
    }

    private boolean needsItem(ItemStack stack) {
        int end = hotbarOnly.get() ? 9 : 36;
        for (int i = 0; i < end; i++) {
            ItemStack saved = loadout[i];
            if (saved.isEmpty() || !matches(saved, stack)) continue;
            if (getNeeded(i, saved) > 0) return true;
        }
        return false;
    }

    private boolean matches(ItemStack saved, ItemStack other) {
        if (saved.isEmpty() || other.isEmpty()) return false;
        if (matchComponents.get()) return ItemStack.isSameItemSameComponents(saved, other);
        return ItemStack.isSameItem(saved, other);
    }

    /**
     * Config loads during client init, before item components are bound.
     * Display stacks are used until a world is available, then replaced with real stacks.
     */
    @SuppressWarnings("deprecation") // Item#builtInRegistryHolder
    private void ensureLoadoutMaterialized() {
        if (!rematerializeLoadout) return;

        for (int i = 0; i < loadout.length; i++) {
            ItemStack stack = loadout[i];
            if (stack.isEmpty()) continue;
            if (!stack.getItem().builtInRegistryHolder().areComponentsBound()) return;

            loadout[i] = new ItemStack(stack.getItem(), stack.getCount());
        }

        rematerializeLoadout = false;
    }

    @Override
    public CompoundTag toTag() {
        CompoundTag tag = super.toTag();
        tag.putBoolean("hasLoadout", hasLoadout);

        ListTag list = new ListTag();
        for (int i = 0; i < loadout.length; i++) {
            ItemStack stack = loadout[i];
            if (stack.isEmpty()) continue;

            CompoundTag slotTag = new CompoundTag();
            slotTag.putInt("slot", i);
            slotTag.putString("id", BuiltInRegistries.ITEM.getKey(stack.getItem()).toString());
            slotTag.putInt("count", stack.getCount());
            list.add(slotTag);
        }
        tag.put("loadout", list);

        return tag;
    }

    @Override
    public Module fromTag(CompoundTag tag) {
        Arrays.fill(loadout, ItemStack.EMPTY);
        hasLoadout = tag.getBooleanOr("hasLoadout", false);
        rematerializeLoadout = false;

        for (Tag element : tag.getListOrEmpty("loadout")) {
            if (!(element instanceof CompoundTag slotTag)) continue;

            int slot = slotTag.getIntOr("slot", -1);
            if (slot < 0 || slot >= loadout.length) continue;

            Identifier id = Identifier.tryParse(slotTag.getStringOr("id", ""));
            if (id == null) continue;

            Item item = BuiltInRegistries.ITEM.getValue(id);
            if (item == Items.AIR) continue;

            int count = Math.max(1, slotTag.getIntOr("count", 1));
            // ItemStack(Item) requires bound components; use display stacks during early load
            loadout[slot] = DisplayItemUtils.toStack(item, count);
            hasLoadout = true;
            rematerializeLoadout = true;
        }

        return super.fromTag(tag);
    }
}
