package net.lunacore.luna_npc.combat;

import net.minecraft.world.entity.LivingEntity;
import net.lunacore.luna_npc.entity.NpcEntity;

// Ticks without getting nearer to the target or being able to hit it; read by the unreachable give-up and safety net.
public final class ChaseProgressTracker {

    private static final double CHASE_PROGRESS_BLOCKS = 1.0;
    private static final double MOVING_SPEED_SQ = 1.0E-4;
    private static final double ROUTE_END_SLACK = 1.0;

    private int ticksWithoutProgress;
    private double closestDistance = Double.MAX_VALUE;

    public void reset() {
        ticksWithoutProgress = 0;
        closestDistance = Double.MAX_VALUE;
    }

    // Once per tick while engaged; canHitNow is whether the target is within one of the NPC's attacks, and
    // strikeReach the farthest it can hit from.
    public int update(NpcEntity npc, LivingEntity target, boolean canHitNow, double strikeReach) {
        double distance = npc.distanceTo(target);
        // A detour around a wall first leads away from the target, so walking a full route counts too, but only
        // one ending where a hit lands: the ground under a flyer is a full route that never gets it in reach.
        net.minecraft.world.phys.Vec3 routeEnd = npc.navigation().fullPathEnd();
        boolean walkingFullRoute = routeEnd != null && npc.navigation().walkingFullPath(npc.position())
                && routeEnd.distanceTo(target.position()) <= strikeReach + ROUTE_END_SLACK
                && npc.getDeltaMovement().horizontalDistanceSqr() > MOVING_SPEED_SQ;
        if (canHitNow || walkingFullRoute || distance < closestDistance - CHASE_PROGRESS_BLOCKS) {
            closestDistance = Math.min(closestDistance, distance);
            ticksWithoutProgress = 0;
        } else {
            ticksWithoutProgress++;
        }
        return ticksWithoutProgress;
    }

    // A landed hit proves the target is reachable.
    public void markProgress() {
        ticksWithoutProgress = 0;
    }

    public int ticksWithoutProgress() {
        return ticksWithoutProgress;
    }
}
