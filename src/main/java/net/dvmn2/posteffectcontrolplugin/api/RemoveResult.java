package net.dvmn2.posteffectcontrolplugin.api;

/**
 * Outcome of removing a grant.
 */
public enum RemoveResult {

    /**
     * The grant was removed.
     */
    OK,

    /**
     * The player had no grant with this name.
     */
    NOT_FOUND,

    /**
     * A handler of the remove event cancelled the removal.
     */
    CANCELLED
}
