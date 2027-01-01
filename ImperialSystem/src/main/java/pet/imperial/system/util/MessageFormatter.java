package pet.imperial.system.util;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.World;
import pet.imperial.system.ranks.Rank;

public final class MessageFormatter {

    public static final Component PREFIX = Component.text("[제국] ", TextColor.color(0xD4AF37), TextDecoration.BOLD);

    private MessageFormatter() {
    }

    public static Component info(String message) {
        return PREFIX.append(Component.text(message, NamedTextColor.WHITE).decoration(TextDecoration.BOLD, false));
    }

    public static Component success(String message) {
        return PREFIX.append(Component.text(message, NamedTextColor.GREEN).decoration(TextDecoration.BOLD, false));
    }

    public static Component warn(String message) {
        return PREFIX.append(Component.text(message, NamedTextColor.GOLD).decoration(TextDecoration.BOLD, false));
    }

    public static Component error(String message) {
        return PREFIX.append(Component.text(message, NamedTextColor.RED).decoration(TextDecoration.BOLD, false));
    }

    public static String formatTsarRoleName(int generation) {
        int safeGen = Math.max(1, generation);
        return "(" + safeGen + "대)차르";
    }

    public static String formatRankTitle(Rank rank, int tsarGeneration) {
        if (rank == Rank.TSAR) {
            return formatTsarRoleName(tsarGeneration);
        }
        return rank.getDisplayName();
    }

    public static String formatDimensionName(World world) {
        if (world == null) {
            return "알 수 없음";
        }
        return switch (world.getEnvironment()) {
            case NORMAL -> "오버월드";
            case NETHER -> "네더";
            case THE_END -> "엔드";
            default -> world.getName();
        };
    }

    public static String toHexString(int rgb) {
        return String.format("#%06X", (rgb & 0xFFFFFF));
    }

    public static String maskUuid(String uuid) {
        if (uuid == null || uuid.length() < 8) {
            return "알 수 없음";
        }
        return uuid.substring(0, 8) + "...";
    }
}
