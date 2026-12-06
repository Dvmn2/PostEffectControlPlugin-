package net.dvmn2.posteffectcontrolplugin.model;

import net.dvmn2.posteffectcontrolplugin.api.ApplyOptions;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * Description of an effect: built-in (the shader lives in the client mod) or from a resource pack. The
 * description of a pack effect comes from the client and is untrusted data.
 * <p>
 * All shaders share one contract: a color (RGB) and up to 8 float parameters p0..p7.
 *
 * @param id               effect id: a short name for built-in effects, {@code namespace:path} for pack effects
 * @param custom           whether the effect comes from a resource pack
 * @param displayName      human readable name
 * @param flashing         whether the effect may flash (hidden by the player's "reduce flashing" setting)
 * @param overHud          whether the effect is drawn over the HUD
 * @param defaultIntensity default intensity, 0..1
 * @param defaultColor     default RGB color
 * @param params           named parameters
 */
public record EffectDef(
        String id,
        boolean custom,
        String displayName,
        boolean flashing,
        boolean overHud,
        float defaultIntensity,
        int defaultColor,
        List<ParamDef> params
) {

    public static final int PARAM_COUNT = ApplyOptions.PARAM_COUNT;

    /**
     * A named parameter mapped to the shader parameter {@code p<index>}.
     */
    public record ParamDef(String name, int index, float def, float min, float max) {
    }

    public EffectDef {
        params = List.copyOf(params);
    }

    /**
     * Returns the default values of all parameters, indexed by p0..p7.
     */
    public float[] defaultParams() {
        float[] values = new float[PARAM_COUNT];
        for (ParamDef param : params) {
            if (param.index() >= 0 && param.index() < PARAM_COUNT) {
                values[param.index()] = param.def();
            }
        }
        return values;
    }

    /**
     * Finds a parameter by name, ignoring case.
     */
    public @Nullable ParamDef findParam(String name) {
        for (ParamDef param : params) {
            if (param.name().equalsIgnoreCase(name)) {
                return param;
            }
        }
        return null;
    }

    /**
     * Finds the parameter mapped to {@code p<index>}.
     */
    public @Nullable ParamDef findParamByIndex(int index) {
        for (ParamDef param : params) {
            if (param.index() == index) {
                return param;
            }
        }
        return null;
    }
}
