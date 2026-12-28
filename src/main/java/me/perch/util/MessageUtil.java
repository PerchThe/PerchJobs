package me.perch.util;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.MiniMessage;
import org.bukkit.command.CommandSender;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class MessageUtil {

    private final MiniMessage miniMessage;
    private static final Pattern HEX_PATTERN = Pattern.compile("[&§]#([A-Fa-f0-9]{6})");
    private static final Pattern LEGACY_HEX_PATTERN = Pattern.compile("[&§]x([&§][A-Fa-f0-9]){6}", Pattern.CASE_INSENSITIVE);
    private static final Pattern LEGACY_CODE_PATTERN = Pattern.compile("[&§]([0-9a-fA-Fk-oK-OrR])");
    private static final String RESET_DECORATIONS = "<!bold><!italic><!underlined><!strikethrough><!obfuscated>";

    public MessageUtil() {
        this.miniMessage = MiniMessage.miniMessage();
    }

    public Component parse(String input) {
        if (input == null || input.isEmpty()) return Component.empty();
        return miniMessage.deserialize(convertLegacyToMiniMessage(input));
    }

    private String convertLegacyToMiniMessage(String input) {
        // Convert &x&R&R&G&G&B&B / §x§R§R§G§G§B§B
        Matcher legacyHexMatcher = LEGACY_HEX_PATTERN.matcher(input);
        StringBuilder sb = new StringBuilder();
        while (legacyHexMatcher.find()) {
            String raw = legacyHexMatcher.group(0).replace("&", "").replace("§", "").substring(1);
            legacyHexMatcher.appendReplacement(sb, RESET_DECORATIONS + "<#" + raw + ">");
        }
        legacyHexMatcher.appendTail(sb);
        String result = sb.toString();

        // Convert &#RRGGBB / §#RRGGBB
        Matcher hexMatcher = HEX_PATTERN.matcher(result);
        sb = new StringBuilder();
        while (hexMatcher.find()) {
            hexMatcher.appendReplacement(sb, RESET_DECORATIONS + "<#" + hexMatcher.group(1) + ">");
        }
        hexMatcher.appendTail(sb);
        result = sb.toString();

        // Convert &0-&f / §0-§f and formatting codes
        Matcher codeMatcher = LEGACY_CODE_PATTERN.matcher(result);
        sb = new StringBuilder();
        while (codeMatcher.find()) {
            char code = Character.toLowerCase(codeMatcher.group(1).charAt(0));
            String replacement = switch (code) {
                case '0' -> RESET_DECORATIONS + "<black>";
                case '1' -> RESET_DECORATIONS + "<dark_blue>";
                case '2' -> RESET_DECORATIONS + "<dark_green>";
                case '3' -> RESET_DECORATIONS + "<dark_aqua>";
                case '4' -> RESET_DECORATIONS + "<dark_red>";
                case '5' -> RESET_DECORATIONS + "<dark_purple>";
                case '6' -> RESET_DECORATIONS + "<gold>";
                case '7' -> RESET_DECORATIONS + "<gray>";
                case '8' -> RESET_DECORATIONS + "<dark_gray>";
                case '9' -> RESET_DECORATIONS + "<blue>";
                case 'a' -> RESET_DECORATIONS + "<green>";
                case 'b' -> RESET_DECORATIONS + "<aqua>";
                case 'c' -> RESET_DECORATIONS + "<red>";
                case 'd' -> RESET_DECORATIONS + "<light_purple>";
                case 'e' -> RESET_DECORATIONS + "<yellow>";
                case 'f' -> RESET_DECORATIONS + "<white>";
                case 'k' -> "<obfuscated>";
                case 'l' -> "<bold>";
                case 'm' -> "<strikethrough>";
                case 'n' -> "<underlined>";
                case 'o' -> "<italic>";
                case 'r' -> "<reset>";
                default -> codeMatcher.group(0);
            };
            codeMatcher.appendReplacement(sb, Matcher.quoteReplacement(replacement));
        }
        codeMatcher.appendTail(sb);
        return sb.toString();
    }

    public void sendMessage(CommandSender sender, String message) {
        if (message == null || message.isEmpty()) return;
        sender.sendMessage(parse(message));
    }
}