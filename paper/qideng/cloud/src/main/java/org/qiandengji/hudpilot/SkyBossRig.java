package org.qiandengji.hudpilot;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.entity.Display;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.Mannequin;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.util.Transformation;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * Multi-part 3D ItemDisplay rig controller attached to custom Spire Mannequins when the
 * optional resource pack is active. Falls back completely when pack is unloaded.
 */
final class SkyBossRig {
    enum RigState {
        IDLE, TELEGRAPH, PHASE3, STAGGERED
    }

    enum PartRole {
        HELM, PAULDRONS, BACK_NODACHI, AURA_RING, WISP_CORE, WARDEN_CREST,
        BOAR_HEAD, NEPENTHES_BLOOM, PLAYER_CLOAK
    }

    private static final class RigPart {
        final PartRole role;
        final ItemDisplay entity;

        RigPart(PartRole role, ItemDisplay entity) {
            this.role = role;
            this.entity = entity;
        }
    }

    private final List<RigPart> parts = new ArrayList<>();
    private final double baseScale;

    private SkyBossRig(double baseScale) {
        this.baseScale = Math.max(0.25, baseScale);
    }

    static SkyBossRig attachBossRig(SkyCity plugin, Player viewer, Mannequin boss, double scale, boolean phase3) {
        SkyBossRig rig = new SkyBossRig(scale);
        Location anchor = boss.getLocation();
        rig.spawnPart(plugin, viewer, anchor, PartRole.HELM, "boss/f1_helm");
        rig.spawnPart(plugin, viewer, anchor, PartRole.PAULDRONS, "boss/f1_pauldrons");
        if (!phase3) {
            rig.spawnPart(plugin, viewer, anchor, PartRole.BACK_NODACHI, "boss/f1_nodachi");
        }
        rig.spawnPart(plugin, viewer, anchor, PartRole.AURA_RING, "boss/f1_aura_ring");
        rig.tick(anchor, anchor.getYaw(), 0, phase3 ? RigState.PHASE3 : RigState.IDLE);
        return rig;
    }

    static SkyBossRig attachWispRig(SkyCity plugin, Player viewer, Mannequin wisp, double scale) {
        SkyBossRig rig = new SkyBossRig(scale);
        Location anchor = wisp.getLocation();
        rig.spawnPart(plugin, viewer, anchor, PartRole.WISP_CORE, "spire/wisp_core");
        rig.tick(anchor, anchor.getYaw(), 0, RigState.IDLE);
        return rig;
    }

    static SkyBossRig attachWardenRig(SkyCity plugin, Player viewer, Mannequin elite, double scale) {
        SkyBossRig rig = new SkyBossRig(scale);
        Location anchor = elite.getLocation();
        rig.spawnPart(plugin, viewer, anchor, PartRole.WARDEN_CREST, "spire/warden_crest");
        rig.tick(anchor, anchor.getYaw(), 0, RigState.IDLE);
        return rig;
    }

    static SkyBossRig attachBoarRig(SkyCity plugin, Player viewer, Mannequin boar, double scale) {
        SkyBossRig rig = new SkyBossRig(scale);
        Location anchor = boar.getLocation();
        rig.spawnPart(plugin, viewer, anchor, PartRole.BOAR_HEAD, "spire/boar_head");
        rig.tick(anchor, anchor.getYaw(), 0, RigState.IDLE);
        return rig;
    }

    static SkyBossRig attachNepenthesRig(SkyCity plugin, Player viewer, Mannequin plant, double scale) {
        SkyBossRig rig = new SkyBossRig(scale);
        Location anchor = plant.getLocation();
        rig.spawnPart(plugin, viewer, anchor, PartRole.NEPENTHES_BLOOM, "spire/nepenthes_bloom");
        rig.tick(anchor, anchor.getYaw(), 0, RigState.IDLE);
        return rig;
    }

    static SkyBossRig attachPlayerCloakRig(SkyCity plugin, Player viewer, Player wearer) {
        SkyBossRig rig = new SkyBossRig(1.0);
        Location anchor = wearer.getLocation();
        rig.spawnPart(plugin, viewer, anchor, PartRole.PLAYER_CLOAK, "spire/coat_midnight_cape");
        rig.tick(anchor, anchor.getYaw(), 0, RigState.IDLE);
        return rig;
    }

    private void spawnPart(SkyCity plugin, Player viewer, Location anchor, PartRole role, String modelKey) {
        ItemStack stack = ItemStack.of(Material.PAPER);
        SkyPack.applySpireModel(true, stack, modelKey);
        Vector3f off = computePartOffset(role, baseScale, anchor.getYaw(), 0, RigState.IDLE);
        Location spawnAt = anchor.clone().add(off.x, off.y, off.z);
        spawnAt.setYaw(0f);
        spawnAt.setPitch(0f);
        ItemDisplay display = anchor.getWorld().spawn(spawnAt, ItemDisplay.class, d -> {
            d.setVisibleByDefault(false);
            d.setPersistent(false);
            d.setInvulnerable(true);
            d.setGravity(false);
            d.setItemDisplayTransform(ItemDisplay.ItemDisplayTransform.NONE);
            d.setBrightness(new Display.Brightness(15, 15));
            d.setTeleportDuration(2);
            d.setInterpolationDelay(0);
            d.setInterpolationDuration(2);
            d.setViewRange(1.5f);
            d.addScoreboardTag("qd_spire_rig");
            d.setItemStack(stack);
            d.setTransformation(new Transformation(
                    new Vector3f(),
                    computePartRotation(role, anchor.getYaw(), 0, RigState.IDLE),
                    computePartScale(role, baseScale, 0, RigState.IDLE),
                    new Quaternionf()));
        });
        viewer.showEntity(plugin, display);
        parts.add(new RigPart(role, display));
    }

    void tick(Location anchor, float yawDeg, int age, RigState state) {
        if (anchor == null || anchor.getWorld() == null) return;
        for (Iterator<RigPart> it = parts.iterator(); it.hasNext(); ) {
            RigPart part = it.next();
            if (!part.entity.isValid()) {
                it.remove();
                continue;
            }
            Vector3f off = computePartOffset(part.role, baseScale, yawDeg, age, state);
            Location target = new Location(anchor.getWorld(),
                    anchor.getX() + off.x, anchor.getY() + off.y, anchor.getZ() + off.z, 0f, 0f);
            part.entity.teleport(target);
            part.entity.setInterpolationDelay(0);
            part.entity.setInterpolationDuration(2);
            part.entity.setTransformation(new Transformation(
                    new Vector3f(),
                    computePartRotation(part.role, yawDeg, age, state),
                    computePartScale(part.role, baseScale, age, state),
                    new Quaternionf()));
        }
    }

    void detachBackNodachi() {
        for (Iterator<RigPart> it = parts.iterator(); it.hasNext(); ) {
            RigPart part = it.next();
            if (part.role == PartRole.BACK_NODACHI) {
                if (part.entity.isValid()) part.entity.remove();
                it.remove();
            }
        }
    }

    void destroy() {
        for (RigPart part : parts) {
            if (part.entity != null && part.entity.isValid()) {
                part.entity.remove();
            }
        }
        parts.clear();
    }

    static Vector3f computePartOffset(PartRole role, double scale, float yawDeg, int age, RigState state) {
        double rad = Math.toRadians(yawDeg);
        float fx = (float) -Math.sin(rad);
        float fz = (float) Math.cos(rad);
        float bob = state == RigState.STAGGERED ? 0f : (float) (Math.sin(age * 0.16) * 0.03 * scale);
        float pitchShift = state == RigState.TELEGRAPH ? (float) (-0.06 * scale)
                : state == RigState.STAGGERED ? (float) (0.10 * scale) : 0f;

        return switch (role) {
            case HELM -> new Vector3f(
                    fx * pitchShift,
                    (float) (1.575 * scale) + bob - (state == RigState.STAGGERED ? (float) (0.12 * scale) : 0f),
                    fz * pitchShift);
            case PAULDRONS -> new Vector3f(
                    fx * (pitchShift * 0.5f),
                    (float) (1.18 * scale) + bob * 0.7f - (state == RigState.STAGGERED ? (float) (0.08 * scale) : 0f),
                    fz * (pitchShift * 0.5f));
            case BACK_NODACHI -> new Vector3f(
                    -fx * (float) (0.34 * scale),
                    (float) (1.18 * scale) + bob * 0.7f,
                    -fz * (float) (0.34 * scale));
            case AURA_RING -> new Vector3f(0f, 0.08f, 0f);
            case WISP_CORE -> new Vector3f(0f, (float) (1.22 * scale + Math.sin(age * 0.24) * 0.14), 0f);
            case WARDEN_CREST -> new Vector3f(0f, (float) (1.575 * scale) + bob * 0.5f, 0f);
            case BOAR_HEAD -> new Vector3f(
                    fx * (float) (0.10 * scale),
                    (float) (1.46 * scale) + bob * 0.8f,
                    fz * (float) (0.10 * scale));
            case NEPENTHES_BLOOM -> new Vector3f(0f, (float) (1.12 * scale + Math.sin(age * 0.18) * 0.08), 0f);
            case PLAYER_CLOAK -> new Vector3f(
                    -fx * 0.30f,
                    0.88f,
                    -fz * 0.30f);
        };
    }

    static Quaternionf computePartRotation(PartRole role, float yawDeg, int age, RigState state) {
        Quaternionf q = new Quaternionf().rotateY((float) Math.toRadians(-yawDeg));
        return switch (role) {
            case HELM, PAULDRONS, WARDEN_CREST -> {
                if (state == RigState.TELEGRAPH) {
                    q.rotateX((float) Math.toRadians(-10.0));
                } else if (state == RigState.STAGGERED) {
                    q.rotateX((float) Math.toRadians(18.0));
                } else {
                    q.rotateZ((float) (Math.sin(age * 0.09) * 0.02));
                }
                yield q;
            }
            case BACK_NODACHI -> {
                if (state == RigState.TELEGRAPH) {
                    q.rotateX((float) Math.toRadians(-10.0));
                }
                yield q.rotateZ((float) Math.toRadians(-142.0));
            }
            case AURA_RING -> {
                float speed = switch (state) {
                    case TELEGRAPH -> 0.18f;
                    case PHASE3 -> 0.12f;
                    case STAGGERED -> 0.02f;
                    case IDLE -> 0.06f;
                };
                yield new Quaternionf().rotateY(age * speed);
            }
            case WISP_CORE -> new Quaternionf()
                    .rotateY(age * 0.14f)
                    .rotateZ((float) (Math.sin(age * 0.20) * 0.12));
            case BOAR_HEAD -> {
                if (state == RigState.TELEGRAPH) {
                    q.rotateX((float) Math.toRadians(-14.0));
                }
                yield q;
            }
            case NEPENTHES_BLOOM -> new Quaternionf()
                    .rotateY(age * 0.06f)
                    .rotateZ((float) (Math.sin(age * 0.14) * 0.08));
            case PLAYER_CLOAK -> q.rotateX((float) (Math.sin(age * 0.18) * 0.06));
        };
    }

    static Vector3f computePartScale(PartRole role, double scale, int age, RigState state) {
        float s = (float) scale;
        return switch (role) {
            case AURA_RING -> {
                float mult = switch (state) {
                    case TELEGRAPH -> 1.24f + (float) (Math.sin(age * 0.45) * 0.05);
                    case PHASE3 -> 1.12f;
                    case STAGGERED -> 0.85f;
                    case IDLE -> 1.0f;
                };
                yield new Vector3f(s * 1.48f * mult);
            }
            case WISP_CORE -> {
                float pulse = 1.0f + (float) (Math.sin(age * 0.24) * 0.05);
                yield new Vector3f(s * 1.15f * pulse);
            }
            case BACK_NODACHI -> new Vector3f(s * 0.72f);
            case HELM, PAULDRONS, WARDEN_CREST -> new Vector3f(s);
            case BOAR_HEAD -> new Vector3f(s * 1.15f);
            case NEPENTHES_BLOOM -> {
                float pulse = 1.0f + (float) (Math.sin(age * 0.18) * 0.05);
                yield new Vector3f(s * 1.25f * pulse);
            }
            case PLAYER_CLOAK -> new Vector3f(1.05f);
        };
    }

    private static void require(boolean cond, String msg) {
        if (!cond) throw new AssertionError(msg);
    }

    public static void main(String[] args) {
        Vector3f backYaw0 = computePartOffset(PartRole.BACK_NODACHI, 1.45, 0f, 0, RigState.IDLE);
        require(backYaw0.z < -0.35f && Math.abs(backYaw0.x) < 0.01f, "back nodachi behind -Z at yaw=0");
        Vector3f backYaw90 = computePartOffset(PartRole.BACK_NODACHI, 1.45, -90f, 0, RigState.IDLE);
        require(backYaw90.x < -0.35f && Math.abs(backYaw90.z) < 0.01f, "back nodachi behind -X at yaw=-90");

        Vector3f helmIdle = computePartOffset(PartRole.HELM, 1.45, 0f, 0, RigState.IDLE);
        Vector3f helmStagger = computePartOffset(PartRole.HELM, 1.45, 0f, 0, RigState.STAGGERED);
        require(helmStagger.y < helmIdle.y, "staggered helm drops below idle");

        float ringIdle = computePartScale(PartRole.AURA_RING, 1.45, 10, RigState.IDLE).x;
        float ringTele = computePartScale(PartRole.AURA_RING, 1.45, 10, RigState.TELEGRAPH).x;
        float ringStag = computePartScale(PartRole.AURA_RING, 1.45, 10, RigState.STAGGERED).x;
        require(ringTele > ringIdle && ringIdle > ringStag, "aura ring scale order telegraph > idle > staggered");

        Vector3f wisp0 = computePartOffset(PartRole.WISP_CORE, 0.92, 0f, 0, RigState.IDLE);
        Vector3f wispPeak = computePartOffset(PartRole.WISP_CORE, 0.92, 0f, 6, RigState.IDLE);
        require(wispPeak.y > wisp0.y, "wisp bobs vertically");

        Vector3f boarOff = computePartOffset(PartRole.BOAR_HEAD, 1.0, 0f, 0, RigState.IDLE);
        require(boarOff.y > 1.3f && computePartScale(PartRole.BOAR_HEAD, 1.0, 0, RigState.IDLE).x > 1.1f, "boar head scaling");

        Vector3f nepOff = computePartOffset(PartRole.NEPENTHES_BLOOM, 0.95, 0f, 6, RigState.IDLE);
        require(nepOff.y > 1.0f && computePartScale(PartRole.NEPENTHES_BLOOM, 0.95, 0, RigState.IDLE).x > 1.1f, "nepenthes bloom scale");

        Vector3f cloakOff = computePartOffset(PartRole.PLAYER_CLOAK, 1.0, 0f, 0, RigState.IDLE);
        require(cloakOff.z < -0.25f && cloakOff.y < 1.2f && Math.abs(cloakOff.x) < 0.01f, "player cloak behind torso below eye");
        System.out.println("SKY_BOSS_RIG_TESTS_PASSED");
    }
}
