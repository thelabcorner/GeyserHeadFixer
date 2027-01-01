package dev.xhue.geyserheadfixer.paper;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.command.CommandSender;
import org.junit.jupiter.api.Test;
import java.lang.reflect.Proxy;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

class PrerequisiteMessagesTest {
    private CommandSender sender(boolean op,boolean permission,List<Component> messages){
        return (CommandSender)Proxy.newProxyInstance(CommandSender.class.getClassLoader(),new Class<?>[]{CommandSender.class},(proxy,method,args)->{
            if(method.getName().equals("isOp"))return op;
            if(method.getName().equals("hasPermission"))return permission;
            if(method.getName().equals("sendMessage")&&args!=null)for(Object arg:args)if(arg instanceof Component c)messages.add(c);
            if(method.getReturnType()==boolean.class)return false;
            return null;
        });
    }
    private static String text(Component c){return PlainTextComponentSerializer.plainText().serialize(c);}
    private static Optional<ClickEvent> click(Component c){
        if(c.clickEvent()!=null)return Optional.of(c.clickEvent());
        return c.children().stream().map(PrerequisiteMessagesTest::click).flatMap(Optional::stream).findFirst();
    }
    @Test void authorizedWarningContainsVisibleSuggestCommand(){
        var messages=new ArrayList<Component>();var source=sender(false,true,messages);
        assertTrue(PaperPrerequisiteMonitor.canFix(source));
        PrerequisiteMessages.warning(source,true);
        assertEquals(2,messages.size());assertTrue(text(messages.get(0)).contains("❌ Geyser custom content is disabled."));
        assertTrue(text(messages.get(1)).contains("/ghf enable-custom-content"));assertTrue(text(messages.get(1)).contains("Restart required"));
        ClickEvent action=click(messages.get(1)).orElseThrow();assertEquals(ClickEvent.Action.SUGGEST_COMMAND,action.action());assertEquals(ClickEvent.suggestCommand("/ghf enable-custom-content"),action);
    }
    @Test void notificationOnlyRecipientGetsNoAction(){
        var messages=new ArrayList<Component>();var source=sender(false,false,messages);
        assertFalse(PaperPrerequisiteMonitor.canFix(source));
        PrerequisiteMessages.warning(source,false);
        assertEquals(2,messages.size());assertTrue(text(messages.get(1)).contains("Ask an operator"));assertTrue(messages.stream().allMatch(m->click(m).isEmpty()));
    }
    @Test void operatorCanFixWithoutExplicitNode(){assertTrue(PaperPrerequisiteMonitor.canFix(sender(true,false,new ArrayList<>())));}
}
