package dimcaftv.carpet_ftv_addition.regen;

import net.minecraft.server.level.ChunkHolder;
import net.minecraft.world.level.chunk.ImposterProtoChunk;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.status.ChunkStatus;

import java.lang.reflect.Constructor;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.concurrent.atomic.AtomicReference;

/**
 * c2me keeps the live world chunk in its FlowSched ItemHolder instead of vanilla
 * ChunkHolder futures, so an in-place replacement must update that reference too.
 */
public final class C2meFullRegen {
    private static final boolean C2ME_PRESENT;
    private static boolean initialized;
    private static Method getBackingHolderMethod;
    private static Method getItemMethod;
    private static Constructor<?> chunkStateConstructor;

    static {
        boolean present;
        try {
            Class.forName("com.ishland.c2me.rewrites.chunksystem.common.TheChunkSystem");
            present = true;
        } catch (Throwable t) {
            present = false;
        }
        C2ME_PRESENT = present;
    }

    private C2meFullRegen() {
    }

    public static boolean isAvailable() {
        return C2ME_PRESENT;
    }

    private static synchronized void ensureInitialized() {
        if (initialized) {
            return;
        }
        try {
            Class<?> itemHolderClass = Class.forName("com.ishland.flowsched.scheduler.ItemHolder");
            getItemMethod = itemHolderClass.getMethod("getItem");
            getBackingHolderMethod = Class.forName(
                            "com.ishland.c2me.rewrites.chunksystem.common.NewChunkHolderVanillaInterface")
                    .getMethod("getBackingHolder");
            Class<?> chunkStateClass = Class.forName(
                    "com.ishland.c2me.rewrites.chunksystem.common.ChunkState");
            Constructor<?> stateCtor = null;
            for (Constructor<?> ctor : chunkStateClass.getDeclaredConstructors()) {
                if (ctor.getParameterCount() == 4) {
                    stateCtor = ctor;
                    break;
                }
            }
            if (stateCtor == null) {
                throw new IllegalStateException("Unsupported c2me ChunkState constructor");
            }
            stateCtor.setAccessible(true);
            chunkStateConstructor = stateCtor;
            initialized = true;
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("Unsupported c2me version for /regenfull", e);
        }
    }

    @SuppressWarnings("unchecked")
    public static void swapChunk(ChunkHolder holder, LevelChunk newChunk) {
        if (!C2ME_PRESENT) {
            return;
        }
        ensureInitialized();
        try {
            Object backing = getBackingHolderMethod.invoke(holder);
            AtomicReference<Object> item = (AtomicReference<Object>) getItemMethod.invoke(backing);
            if (item == null) {
                throw new IllegalStateException("c2me item holder not found");
            }
            Object state = chunkStateConstructor.newInstance(
                    newChunk,
                    new ImposterProtoChunk(newChunk, false),
                    ChunkStatus.FULL,
                    false);
            item.set(state);
            try {
                newChunk.getClass().getMethod("c2me$setBlockTicking", boolean.class).invoke(newChunk, true);
            } catch (NoSuchMethodException ignored) {
            }
        } catch (InvocationTargetException e) {
            throw new IllegalStateException("Failed to replace c2me chunk", e.getCause());
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("Failed to replace c2me chunk", e);
        }
    }
}
