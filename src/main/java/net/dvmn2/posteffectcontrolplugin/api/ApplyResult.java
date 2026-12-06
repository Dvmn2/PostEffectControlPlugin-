package net.dvmn2.posteffectcontrolplugin.api;

/**
 * Outcome of granting an effect.
 */
public enum ApplyResult {

    /**
     * The effect was granted; an earlier grant with the same name was replaced.
     */
    OK,

    /**
     * The name is not a built-in effect, a preset or a valid resource pack effect id.
     */
    UNKNOWN,

    /**
     * The player's layer limit would be exceeded.
     */
    LIMIT,

    /**
     * A handler of the apply event cancelled the grant.
     */
    CANCELLED
}
