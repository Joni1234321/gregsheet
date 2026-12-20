package com.gtceu.calcboard
import java.util.concurrent.atomic.AtomicBoolean
import net.minecraft.SharedConstants
import net.minecraft.server.Bootstrap
import net.minecraftforge.common.MinecraftForge
import org.junit.jupiter.api.extension.BeforeAllCallback
import org.junit.jupiter.api.extension.ExtensionContext
/** Starts Minecraft's registries once for the tests that need items, fluids or GregTech. */
class TestMinecraftBootstrap : BeforeAllCallback {
    override fun beforeAll(context: ExtensionContext) { ensureBootstrapped() }

    companion object {
        val BOOTSTRAPPED = AtomicBoolean(false)

        fun ensureBootstrapped() {
            if (!BOOTSTRAPPED.compareAndSet(false, true)) return
            try {
                SharedConstants.tryDetectVersion()
                val field = Bootstrap::class.java.getDeclaredField("isBootstrapped")
                field.isAccessible = true
                if (!field.getBoolean(null)) Bootstrap.bootStrap()
            } catch (ignored: Throwable) {}
            try { MinecraftForge.EVENT_BUS.start() } catch (ignored: Throwable) {}
            TestMultiblockFixtures.initTestEnvironmentDefaults()
        }
    }
}
