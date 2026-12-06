package net.dvmn2.posteffectcontrolplugin.api;

/**
 * What triggered a change of a player's effects.
 */
public enum EffectCause {

    /**
     * A call of {@link PostEffectApi} by another plugin.
     */
    API,

    /**
     * The {@code /posteffect} command.
     */
    COMMAND
}
