package dev.xhue.geyserheadfixer.paper;
import dev.xhue.geyserheadfixer.core.GeyserConfigRepair;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.event.HoverEvent;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.minimessage.MiniMessage;
import org.bukkit.command.CommandSender;

final class PrerequisiteMessages {
    private static final MiniMessage MM=MiniMessage.miniMessage();
    private static final Component PREFIX=MM.deserialize("<gradient:#5eead4:#38bdf8>HeadFixer</gradient> <dark_gray>»</dark_gray> ");
    private static final String COMMAND="/ghf enable-custom-content";
    private PrerequisiteMessages(){}
    static void warning(CommandSender sender,boolean canFix){
        sender.sendMessage(PREFIX.append(MM.deserialize("<red>❌</red> <gray>Geyser custom content is disabled.</gray>")));
        if(canFix){
            sender.sendMessage(Component.text("  › ",NamedTextColor.GRAY)
                .append(Component.text(COMMAND,NamedTextColor.AQUA).decorate(TextDecoration.UNDERLINED)
                    .clickEvent(ClickEvent.suggestCommand(COMMAND))
                    .hoverEvent(HoverEvent.showText(Component.text("Enable the setting in Geyser's config.",NamedTextColor.GRAY))))
                .append(Component.text("  •  Restart required.",NamedTextColor.GRAY)));
        }else sender.sendMessage(Component.text("  › Ask an operator to enable custom content.",NamedTextColor.GRAY));
    }
    static void result(CommandSender sender,GeyserConfigRepair.Result result){
        switch(result.status()){
            case CHANGED -> {
                sender.sendMessage(PREFIX.append(MM.deserialize("<green>✔</green> <gray>Custom content enabled. Backup saved.</gray>")));
                sender.sendMessage(Component.text("  › Cold restart Geyser; reload is not enough.",NamedTextColor.GRAY));
            }
            case ALREADY_ENABLED -> {
                sender.sendMessage(PREFIX.append(MM.deserialize("<yellow>⚠</yellow> <gray>Custom content is already enabled on disk.</gray>")));
                sender.sendMessage(Component.text("  › Cold restart Geyser or check config overrides.",NamedTextColor.GRAY));
            }
            case NOT_EXPLICIT,UNSUPPORTED -> {
                sender.sendMessage(PREFIX.append(MM.deserialize("<red>❌</red> <gray>Cannot safely locate a disabled setting.</gray>")));
                sender.sendMessage(Component.text("  › Edit gameplay.enable-custom-content manually.",NamedTextColor.GRAY));
            }
            case BUSY -> sender.sendMessage(PREFIX.append(MM.deserialize("<yellow>⚠</yellow> <gray>Config repair is in progress. Try again.</gray>")));
            case FAILED -> {
                sender.sendMessage(PREFIX.append(MM.deserialize("<red>❌</red> <gray>Could not safely repair Geyser's config.</gray>")));
                sender.sendMessage(Component.text("  › Check file permissions or edit manually.",NamedTextColor.GRAY));
            }
        }
    }
    static void unavailable(CommandSender sender){
        sender.sendMessage(PREFIX.append(MM.deserialize("<red>❌</red> <gray>No local Geyser instance.</gray>")));
        sender.sendMessage(Component.text("  › Run the command on the Geyser host.",NamedTextColor.GRAY));
    }
}
