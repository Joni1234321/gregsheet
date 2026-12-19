package com.gtceu.calcboard.client.web;

import java.util.concurrent.Callable;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;

/**
 * Runs web server work on the game's main thread, where boards may be read and changed safely.
 * Without a running game (in tests) the work runs on the calling thread.
 */
final class GameThread {

    private static final long TIMEOUT_SECONDS = 5;

    private GameThread() {}

    static <T> T call(Callable<T> work) throws Exception {
        net.minecraft.client.Minecraft mc = gameOrNull();
        if (mc == null || mc.isSameThread()) {
            return work.call();
        }
        CompletableFuture<T> result = mc.submit(() -> {
            try {
                return work.call();
            } catch (Exception e) {
                throw new WrappedException(e);
            }
        });
        try {
            return result.get(TIMEOUT_SECONDS, TimeUnit.SECONDS);
        } catch (ExecutionException e) {
            if (e.getCause() instanceof WrappedException wrapped) throw wrapped.inner;
            throw e;
        }
    }

    static net.minecraft.client.Minecraft gameOrNull() {
        try {
            if (java.awt.GraphicsEnvironment.isHeadless()) return null;
            return net.minecraft.client.Minecraft.getInstance();
        } catch (Throwable notInGame) {
            return null;
        }
    }

    private static final class WrappedException extends RuntimeException {
        private final Exception inner;

        WrappedException(Exception inner) {
            super(inner);
            this.inner = inner;
        }
    }
}
