package net.dvmn2.posteffectcontrolplugin.api;

/**
 * Read-only view of one grant of an effect or a preset to an online player.
 *
 * @param name            effect or preset name the player was given (lowercase)
 * @param remainingMillis time left in milliseconds, or {@link PostEffectApi#DURATION_INFINITE}
 * @param intensity       overall intensity, 0..1
 * @param fadeInMs        fade-in time in milliseconds
 * @param fadeOutMs       fade-out time in milliseconds
 * @param layerCount      number of layers the grant consists of (a preset has several)
 */
public record ActiveEffect(String name, long remainingMillis, float intensity, int fadeInMs, int fadeOutMs,
                           int layerCount) {
}
