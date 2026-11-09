package net.dvmn2.posteffectcontrolplugin.model;

import org.jetbrains.annotations.Nullable;

/**
 * Effect state reported by the client mod.
 */
public enum ClientState {
    WORKING(0),
    READY(1),
    FAILED(2);

    private final int id;

    ClientState(int id) {
        this.id = id;
    }

    /**
     * Returns the id used on the wire.
     */
    public int getId() {
        return id;
    }

    /**
     * Finds a state by its wire id, or {@code null} when the id is unknown.
     */
    public static @Nullable ClientState fromId(int id) {
        for (ClientState state : values()) {
            if (state.id == id) {
                return state;
            }
        }
        return null;
    }
}
