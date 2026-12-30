package dimcaftv.carpet_ftv_addition.regen;

import net.minecraft.server.level.DistanceManager;

import java.util.*;

/**
 * Temporary tick suppression for chunks being fully regenerated. Mods like ServerCore cache
 * block-ticking chunks for several ticks and filter them only via DistanceManager range checks;
 * c2me's status-driven downgrade bypasses those vanilla ticket checks.
 */
public final class FullRegenTickingGuard {
    private static final int STALE_CACHE_TICKS = 25;
    private static final Map<DistanceManager, Set<Long>> SUPPRESSED = new IdentityHashMap<>();
    private static final List<PendingRelease> PENDING = new ArrayList<>();
    private static long currentTick;

    private FullRegenTickingGuard() {
    }

    public static void suppress(DistanceManager distanceManager, long pos) {
        SUPPRESSED.computeIfAbsent(distanceManager, ignored -> new HashSet<>()).add(pos);
    }

    public static void releaseAfter(DistanceManager distanceManager, long pos) {
        Set<Long> set = SUPPRESSED.get(distanceManager);
        if (set == null || !set.contains(pos)) {
            return;
        }
        PENDING.add(new PendingRelease(distanceManager, pos, currentTick + STALE_CACHE_TICKS));
    }

    public static boolean isSuppressed(DistanceManager distanceManager, long pos) {
        Set<Long> set = SUPPRESSED.get(distanceManager);
        return set != null && set.contains(pos);
    }

    public static void tick() {
        currentTick++;
        if (PENDING.isEmpty()) {
            return;
        }
        Iterator<PendingRelease> iterator = PENDING.iterator();
        while (iterator.hasNext()) {
            PendingRelease release = iterator.next();
            if (release.deadline <= currentTick) {
                iterator.remove();
                Set<Long> set = SUPPRESSED.get(release.distanceManager);
                if (set != null) {
                    set.remove(release.pos);
                    if (set.isEmpty()) {
                        SUPPRESSED.remove(release.distanceManager);
                    }
                }
            }
        }
    }

    public static void reset() {
        SUPPRESSED.clear();
        PENDING.clear();
        currentTick = 0;
    }

    private record PendingRelease(DistanceManager distanceManager, long pos, long deadline) {
    }
}
