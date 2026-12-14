package stunslam;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.event.client.player.ClientPreAttackCallback;
import net.fabricmc.fabric.api.event.player.AttackEntityCallback;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.util.InputUtil;
import net.minecraft.enchantment.Enchantments;
import net.minecraft.entity.Entity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.registry.tag.ItemTags;
import net.minecraft.text.Text;
import net.minecraft.util.ActionResult;
import net.minecraft.util.Hand;
import net.minecraft.util.hit.EntityHitResult;
import org.lwjgl.glfw.GLFW;

import java.util.function.Predicate;

public class StunSlam implements ClientModInitializer {
    private boolean enabled = true;
    private boolean ownAttack = false;
    private int step = 0;
    private LivingEntity target;
    private int axeSlot, maceSlot, originalSlot;

    @Override
    public void onInitializeClient() {
        KeyBinding toggle = KeyBindingHelper.registerKeyBinding(new KeyBinding(
                "key.stunslam.toggle", InputUtil.Type.KEYSYM, GLFW.GLFW_KEY_J, KeyBinding.Category.MISC));

        // espada y mazo
        AttackEntityCallback.EVENT.register((player, world, hand, entity, hit) -> {
            MinecraftClient mc = MinecraftClient.getInstance();
            if (!world.isClient() || player != mc.player || ownAttack) return ActionResult.PASS;
            // mientras corre el combo se ignoran los clics extra
            if (step != 0) return ActionResult.FAIL;

            ItemStack held = player.getMainHandStack();
            if (!held.isOf(Items.MACE) && !held.isIn(ItemTags.SWORDS)) return ActionResult.PASS;

            return tryStart(mc, player, entity) ? ActionResult.FAIL : ActionResult.PASS;
        });

        // lanzas: su golpe no pasa por AttackEntityCallback
        ClientPreAttackCallback.EVENT.register((mc, player, clickCount) -> {
            if (step != 0) return true;
            if (clickCount == 0) return false;
            if (!player.getMainHandStack().isIn(ItemTags.SPEARS)) return false;
            if (!(mc.crosshairTarget instanceof EntityHitResult result)) return false;

            Entity entity = result.getEntity();
            // el hacha y el mazo llegan a 3 bloques, menos que la lanza
            if (entity.getBoundingBox().squaredMagnitude(player.getEyePos()) > 9.0) return false;

            return tryStart(mc, player, entity);
        });

        ClientTickEvents.END_CLIENT_TICK.register(mc -> {
            while (toggle.wasPressed()) {
                enabled = !enabled;
                if (mc.player != null) {
                    mc.player.sendMessage(Text.literal("Stun slam: " + (enabled ? "ON" : "OFF")), true);
                }
            }
            if (step == 0) return;
            if (mc.player == null || mc.interactionManager == null) {
                step = 0;
                return;
            }
            if (step == 1) {
                attack(mc, axeSlot);      // tick 1: hacha, rompe el escudo
                step = 2;
            } else if (step == 2) {
                attack(mc, maceSlot);     // tick 2: mazo
                step = 3;
            } else {
                mc.player.getInventory().setSelectedSlot(originalSlot);
                step = 0;
                target = null;
            }
        });
    }

    private boolean tryStart(MinecraftClient mc, PlayerEntity player, Entity entity) {
        if (!enabled || !(entity instanceof LivingEntity living) || !living.isBlocking()) return false;
        // solo cayendo
        if (player.isOnGround() || player.getVelocity().y >= 0) return false;

        axeSlot = findSlot(mc, s -> s.isIn(ItemTags.AXES));
        maceSlot = findSlot(mc, s -> s.isOf(Items.MACE) && s.getEnchantments()
                .getEnchantments().stream().anyMatch(e -> e.matchesKey(Enchantments.WIND_BURST)));
        if (axeSlot < 0 || maceSlot < 0) return false;

        originalSlot = player.getInventory().getSelectedSlot();
        target = living;
        step = 1;
        return true;
    }

    private void attack(MinecraftClient mc, int slot) {
        if (target == null || !target.isAlive()) return;
        mc.player.getInventory().setSelectedSlot(slot);
        ownAttack = true;
        mc.interactionManager.attackEntity(mc.player, target);
        mc.player.swingHand(Hand.MAIN_HAND);
        ownAttack = false;
    }

    private int findSlot(MinecraftClient mc, Predicate<ItemStack> test) {
        for (int i = 0; i < 9; i++) {
            if (test.test(mc.player.getInventory().getStack(i))) return i;
        }
        return -1;
    }
}
