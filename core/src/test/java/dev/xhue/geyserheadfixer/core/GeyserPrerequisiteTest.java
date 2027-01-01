package dev.xhue.geyserheadfixer.core;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import static dev.xhue.geyserheadfixer.core.GeyserPrerequisite.State.*;
public class GeyserPrerequisiteTest {
    public interface Gameplay{boolean enableCustomContent();}
    public interface Configuration{Gameplay gameplay();}
    public record Runtime(boolean enabled){public Configuration config(){return ()->()->enabled;}}
    public record Legacy(boolean enabled){public OldConfig getConfig(){return ()->enabled;}}
    public interface OldConfig{boolean isAddNonBedrockItems();}
    @Test void detectsRuntimeBoolean(){assertEquals(ENABLED,GeyserPrerequisite.probe(new Runtime(true)));assertEquals(DISABLED,GeyserPrerequisite.probe(new Runtime(false)));}
    @Test void legacyBoolean(){assertEquals(ENABLED,GeyserPrerequisite.probe(new Legacy(true)));assertEquals(DISABLED,GeyserPrerequisite.probe(new Legacy(false)));}
    @Test void unknownIsNotDisabled(){assertEquals(UNKNOWN,GeyserPrerequisite.probe(null));assertEquals(UNKNOWN,GeyserPrerequisite.probe(new Object()));}
    @Test void onlyOpsOrAuthorizedRecipientsWhenDisabled(){
        assertTrue(GeyserPrerequisite.shouldNotify(DISABLED,true,false));assertTrue(GeyserPrerequisite.shouldNotify(DISABLED,false,true));
        assertFalse(GeyserPrerequisite.shouldNotify(DISABLED,false,false));assertFalse(GeyserPrerequisite.shouldNotify(UNKNOWN,true,true));assertFalse(GeyserPrerequisite.shouldNotify(ENABLED,true,true));
    }
}
