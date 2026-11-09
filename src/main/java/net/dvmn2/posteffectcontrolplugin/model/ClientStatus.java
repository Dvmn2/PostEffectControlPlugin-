package net.dvmn2.posteffectcontrolplugin.model;

/**
 * Last status reported by a player's client mod.
 *
 * @param state     what the client is doing
 * @param message   sanitized technical text; shown only through unparsed placeholders
 * @param iris      whether the client runs Iris with a shader pack
 * @param rendering whether effects are drawn right now
 * @param layers    number of layers the client currently has
 */
public record ClientStatus(ClientState state, String message, boolean iris, boolean rendering, int layers) {
}
