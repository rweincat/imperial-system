package pet.imperial.system.util;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.World;
import pet.imperial.system.i18n.I18n;
import pet.imperial.system.ranks.Rank;

public final class MessageFormatter {

    private static final TextColor PREFIX_COLOR = TextColor.color(0xD4AF37);

    private MessageFormatter() {
    }

    public static Component prefix() {
        return Component.text(I18n.prefix(), PREFIX_COLOR, TextDecoration.BOLD);
    }

    public static Component info(String message) {
        return prefix().append(Component.text(message, NamedTextColor.WHITE).decoration(TextDecoration.BOLD, false));
    }

    public static Component success(String message) {
        return prefix().append(Component.text(message, NamedTextColor.GREEN).decoration(TextDecoration.BOLD, false));
    }

    public static Component warn(String message) {
        return prefix().append(Component.text(message, NamedTextColor.GOLD).decoration(TextDecoration.BOLD, false));
    }

    public static Component error(String message) {
        return prefix().append(Component.text(message, NamedTextColor.RED).decoration(TextDecoration.BOLD, false));
    }

    public static String formatTsarRoleName(int generation) {
        return I18n.tsarTitle(generation);
    }

    public static String formatRankTitle(Rank rank, int tsarGeneration) {
        return I18n.rankTitle(rank, tsarGeneration);
    }

    public static String formatDimensionName(World world) {
        return I18n.dimensionName(world);
    }

    public static String toHexString(int rgb) {
        return String.format("#%06X", (rgb & 0xFFFFFF));
    }

    public static String maskUuid(String uuid) {
        if (uuid == null || uuid.length() < 8) {
            return I18n.unknown();
        }
        return uuid.substring(0, 8) + "...";
    }
}
