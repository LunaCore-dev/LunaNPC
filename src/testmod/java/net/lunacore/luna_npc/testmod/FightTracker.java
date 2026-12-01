package net.lunacore.luna_npc.testmod;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.phys.Vec3;
import net.lunacore.luna_npc.api.NpcInstance;

// /lunatest track <seconds>: records every NPC in the caller's level and its target each tick, plus shots and
// target changes, into run/lunatest-tracks/<time>.json for scripts/plot_fight.py to draw.
final class FightTracker {

    private static Recording active;

    private FightTracker() {
    }

    static void register() {
        ServerTickEvents.END_SERVER_TICK.register(FightTracker::tick);
        net.lunacore.luna_npc.api.LunaNpcEvents.onCombatEvent((npc, tag, target) -> {
            if (active != null && npc instanceof Entity entity) {
                active.event("custom", entity, entity.position(), tag);
            }
        });
        ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
            if (active != null && entity instanceof Projectile projectile && projectile.getOwner() != null) {
                active.event("shot", projectile.getOwner(), projectile.position(), null);
            }
        });
    }

    static int start(CommandSourceStack source, int seconds) {
        if (active != null) {
            active.write(source.getServer());
        }
        active = new Recording(source.getLevel(), seconds * 20);
        source.sendSuccess(() -> Component.literal("§aTracking fights for " + seconds + " s."), false);
        return 1;
    }

    static int stop(CommandSourceStack source) {
        if (active == null) {
            source.sendFailure(Component.literal("No fight tracking running."));
            return 0;
        }
        Path path = active.write(source.getServer());
        active = null;
        source.sendSuccess(() -> Component.literal("§aTrack written to " + path), false);
        return 1;
    }

    private static void tick(MinecraftServer server) {
        if (active == null) {
            return;
        }
        active.sample();
        if (active.ticks >= active.durationTicks) {
            Path path = active.write(server);
            active = null;
            LunaNpcTestMod.LOGGER.info("[lunatest] track written to {}", path);
        }
    }

    private static final class Recording {
        final ServerLevel level;
        final int durationTicks;
        int ticks;
        final JsonObject entities = new JsonObject();
        final JsonArray events = new JsonArray();
        final Map<UUID, LivingEntity> lastTarget = new HashMap<>();
        final Map<UUID, Float> lastHealth = new HashMap<>();
        final Map<UUID, Boolean> lastSwing = new HashMap<>();

        Recording(ServerLevel level, int durationTicks) {
            this.level = level;
            this.durationTicks = durationTicks;
        }

        void sample() {
            Map<UUID, LivingEntity> watched = new HashMap<>();
            for (Entity entity : level.getAllEntities()) {
                if (!(entity instanceof NpcInstance npc)) {
                    continue;
                }
                LivingEntity target = npc.combatTarget();
                watched.put(entity.getUUID(), (LivingEntity) entity);
                if (target != null) {
                    watched.put(target.getUUID(), target);
                }
                if (lastTarget.get(entity.getUUID()) != target) {
                    event("target", entity, entity.position(), target == null ? "-" : target.getName().getString());
                    lastTarget.put(entity.getUUID(), target);
                }
            }
            for (LivingEntity living : watched.values()) {
                sampleOne(living);
            }
            ticks++;
        }

        void sampleOne(LivingEntity living) {
            String key = living.getUUID().toString();
            JsonObject track = entities.getAsJsonObject(key);
            if (track == null) {
                track = new JsonObject();
                track.addProperty("name", living.getName().getString());
                track.addProperty("npc", living instanceof NpcInstance);
                track.add("samples", new JsonArray());
                entities.add(key, track);
            }
            JsonObject sample = new JsonObject();
            sample.addProperty("t", ticks);
            sample.addProperty("x", round(living.getX()));
            sample.addProperty("y", round(living.getY()));
            sample.addProperty("z", round(living.getZ()));
            sample.addProperty("hp", round(living.getHealth()));
            sample.addProperty("draw", living.isUsingItem() ? living.getTicksUsingItem() : 0);
            if (living instanceof NpcInstance npc) {
                LivingEntity target = npc.combatTarget();
                sample.addProperty("range", npc.activeAttackRange().name());
                sample.addProperty("phase", npc.activeCombatPhase());
                if (target != null) {
                    sample.addProperty("target", target.getUUID().toString());
                    sample.addProperty("dist", round(living.distanceTo(target)));
                }
            }
            track.getAsJsonArray("samples").add(sample);
            Float before = lastHealth.put(living.getUUID(), living.getHealth());
            if (before != null && living.getHealth() < before - 0.01F) {
                event("hurt", living, living.position(), String.valueOf(round(before - living.getHealth())));
            } else if (before != null && living.getHealth() > before + 0.01F) {
                event("heal", living, living.position(), String.valueOf(round(living.getHealth() - before)));
            }
            boolean swinging = living.isSwinging();
            if (swinging && !Boolean.TRUE.equals(lastSwing.get(living.getUUID()))) {
                event("swing", living, living.position(), null);
            }
            lastSwing.put(living.getUUID(), swinging);
        }

        void event(String type, Entity who, Vec3 at, String detail) {
            JsonObject event = new JsonObject();
            event.addProperty("t", ticks);
            event.addProperty("type", type);
            event.addProperty("who", who.getUUID().toString());
            event.addProperty("name", who.getName().getString());
            event.addProperty("x", round(at.x));
            event.addProperty("z", round(at.z));
            if (detail != null) {
                event.addProperty("detail", detail);
            }
            events.add(event);
        }

        Path write(MinecraftServer server) {
            JsonObject root = new JsonObject();
            root.addProperty("ticks", ticks);
            root.add("entities", entities);
            root.add("events", events);
            Path dir = server.getServerDirectory().resolve("lunatest-tracks");
            Path file = dir.resolve(LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss")) + ".json");
            try {
                Files.createDirectories(dir);
                Files.writeString(file, new GsonBuilder().create().toJson(root), StandardCharsets.UTF_8);
                Files.writeString(dir.resolve("latest.txt"), file.toAbsolutePath().toString(), StandardCharsets.UTF_8);
            } catch (IOException exception) {
                LunaNpcTestMod.LOGGER.warn("[lunatest] could not write track {}", file, exception);
            }
            return file;
        }

        private static double round(double value) {
            return Math.round(value * 100.0) / 100.0;
        }
    }
}
