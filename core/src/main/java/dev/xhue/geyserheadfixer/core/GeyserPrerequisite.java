package dev.xhue.geyserheadfixer.core;

import java.lang.reflect.*;

/** Runtime probe, not a guess based on a missing skull event or a stale YAML file. */
public final class GeyserPrerequisite {
    public enum State { ENABLED, DISABLED, UNKNOWN }
    public static final String NOTIFY_PERMISSION="geyserheadfixer.notify";
    public static final String FIX_PERMISSION="geyserheadfixer.fixconfig";
    public static final String KEY="gameplay.enable-custom-content";
    public static final String ERROR="Geyser custom content is disabled. Head textures cannot register.";
    public static final String RESTART="Cold restart Geyser to apply the setting (not /geyser reload).";
    private GeyserPrerequisite(){}
    public static State probe(Object api){
        if(api==null)return State.UNKNOWN;
        try{
            Method config=api.getClass().getMethod("config");
            Object value=config.invoke(api);
            Method gameplay=config.getReturnType().getMethod("gameplay");
            Object game=gameplay.invoke(value);
            Object enabled=gameplay.getReturnType().getMethod("enableCustomContent").invoke(game);
            if(enabled instanceof Boolean b)return b?State.ENABLED:State.DISABLED;
        }catch(ReflectiveOperationException|RuntimeException|LinkageError ignored){}
        // Compatibility with older public implementation config getter, never invent disabled on failure.
        try{
            Method config=api.getClass().getMethod("getConfig");
            Object value=config.invoke(api);
            Object enabled=config.getReturnType().getMethod("isAddNonBedrockItems").invoke(value);
            if(enabled instanceof Boolean b)return b?State.ENABLED:State.DISABLED;
        }catch(ReflectiveOperationException|RuntimeException|LinkageError ignored){}
        return State.UNKNOWN;
    }
    public static boolean shouldNotify(State state,boolean operator,boolean permitted){
        return state==State.DISABLED&&(operator||permitted);
    }
}
