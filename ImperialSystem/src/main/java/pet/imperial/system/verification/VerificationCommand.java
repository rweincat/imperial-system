package pet.imperial.system.verification;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import pet.imperial.system.ImperialSystem;
import pet.imperial.system.database.PlayerRepository;
import pet.imperial.system.database.model.ImperialState;
import pet.imperial.system.database.model.PlayerRecord;
import pet.imperial.system.i18n.I18n;
import pet.imperial.system.i18n.Language;
import pet.imperial.system.util.MessageFormatter;

import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;

public class VerificationCommand implements CommandExecutor, TabCompleter {

    private final ImperialSystem plugin;
    private final VerificationManager verificationManager;
    private final PlayerRepository playerRepository;

    public VerificationCommand(ImperialSystem plugin,
                               VerificationManager verificationManager,
                               PlayerRepository playerRepository) {
        this.plugin = plugin;
        this.verificationManager = verificationManager;
        this.playerRepository = playerRepository;
    }

    @Override
    public boolean onCommand(@NotNull CommandSender sender,
                             @NotNull Command command,
                             @NotNull String label,
                             @NotNull String[] args) {
        if (args.length == 0) {
            sender.sendMessage(MessageFormatter.info(I18n.text(
                    "Usage: /imperial verify | /imperial info | /imperial language <en|ko>",
                    "사용법: /imperial verify (인증) | /imperial info (정보) | /imperial language <en|ko>")));
            return true;
        }

        String sub = args[0].trim().toLowerCase(Locale.ROOT);
        if (sub.equals("language") || sub.equals("lang") || sub.equals("언어")) {
            if (!sender.isOp() && !sender.hasPermission("imperial.admin")) {
                sender.sendMessage(MessageFormatter.error(I18n.text(
                        "Only server administrators (OP) can change the language.",
                        "언어 변경은 서버 관리자(OP)만 실행할 수 있습니다.")));
                return true;
            }
            if (args.length < 2) {
                sender.sendMessage(MessageFormatter.info(I18n.text(
                        "Current language: **" + I18n.get().getNativeName() + "** (`" + I18n.get().getCode()
                                + "`) — Usage: /imperial language <en|ko>",
                        "현재 언어: **" + I18n.get().getNativeName() + "** (`" + I18n.get().getCode()
                                + "`) — 사용법: /imperial language <en|ko>")));
                return true;
            }
            Optional<Language> langOpt = Language.parse(args[1]);
            if (langOpt.isEmpty()) {
                sender.sendMessage(MessageFormatter.error(I18n.text(
                        "Unknown language. Available: `en` (English), `ko` (한국어)",
                        "지원하지 않는 언어입니다. 사용 가능: `en` (English), `ko` (한국어)")));
                return true;
            }
            Language targetLang = langOpt.get();
            Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
                plugin.setLanguage(targetLang);
                Bukkit.getScheduler().runTask(plugin, () -> sender.sendMessage(MessageFormatter.success(
                        targetLang == Language.KO
                                ? "언어가 **한국어 (ko)** 로 변경되었습니다."
                                : "Language has been changed to **English (en)**.")));
            });
            return true;
        }

        if (!(sender instanceof Player player)) {
            sender.sendMessage(MessageFormatter.error(I18n.text(
                    "This subcommand can only be used by players.",
                    "이 명령어는 플레이어만 사용할 수 있습니다.")));
            return true;
        }

        if (sub.equals("verify") || sub.equals("인증")) {
            UUID uuid = player.getUniqueId();
            String name = player.getName();
            if (!plugin.getConfigManager().isRequireGameCode()) {
                String cmdHint = I18n.text("!link " + name, "!마크 " + name);
                player.sendMessage(MessageFormatter.info(I18n.text(
                        "Direct verification is enabled. While online, run ",
                        "현재 코드 없이 바로 연동됩니다. 접속한 상태로 Discord에서 "))
                        .append(Component.text(cmdHint, TextColor.color(0xFFD166), TextDecoration.BOLD))
                        .append(Component.text(I18n.text(" in Discord.", " 를 입력하세요."), NamedTextColor.WHITE)));
                return true;
            }
            Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
                VerificationManager.IssueResult result = verificationManager.issueCode(uuid, name);
                Bukkit.getScheduler().runTask(plugin, () -> {
                    if (!player.isOnline()) {
                        return;
                    }
                    if (!result.success()) {
                        player.sendMessage(MessageFormatter.error(result.codeOrError()));
                        return;
                    }
                    String cmdHint = I18n.text(
                            "!link " + name + " " + result.codeOrError(),
                            "!마크 " + name + " " + result.codeOrError());
                    player.sendMessage(MessageFormatter.success(I18n.text(
                            "A one-time verification code has been issued.",
                            "일회용 인증 코드가 발급되었습니다.")));
                    player.sendMessage(
                            MessageFormatter.info(I18n.text("Run ", "Discord에서 "))
                                    .append(Component.text(cmdHint,
                                            TextColor.color(0xFFD166), TextDecoration.BOLD))
                                    .append(Component.text(I18n.text(" in Discord.", " 를 입력하세요."), NamedTextColor.WHITE))
                    );
                    player.sendMessage(MessageFormatter.warn(I18n.text(
                            "Expires in " + result.expirationMinutes() + " min · Single use · Do not share.",
                            "유효기간: " + result.expirationMinutes() + "분 · 1회 사용 가능 · 타인에게 공유하지 마세요.")));
                });
            });
            return true;
        }

        if (sub.equals("info") || sub.equals("status") || sub.equals("정보")) {
            UUID uuid = player.getUniqueId();
            Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
                Optional<PlayerRecord> recordOpt = playerRepository.findByUuid(uuid);
                ImperialState state = plugin.getImperialRepository().getState();
                Bukkit.getScheduler().runTask(plugin, () -> {
                    if (!player.isOnline()) {
                        return;
                    }
                    if (recordOpt.isEmpty()) {
                        player.sendMessage(MessageFormatter.warn(I18n.text(
                                "No imperial record found yet. Please try again shortly.",
                                "아직 제국 기록이 없습니다. 잠시 후 다시 시도하세요.")));
                        return;
                    }
                    PlayerRecord rec = recordOpt.get();
                    String rankTitle = rec.verified()
                            ? MessageFormatter.formatRankTitle(rec.rank(), state.tsarGeneration())
                            : I18n.text("Unverified (link required)", "미인증 (연동 필요)");
                    player.sendMessage(MessageFormatter.info(I18n.text(
                            "Account: " + rec.minecraftName() + " | Status: " + (rec.verified() ? "Verified" : "Unverified"),
                            "계정: " + rec.minecraftName() + " | 상태: " + (rec.verified() ? "인증 완료" : "미인증"))));
                    player.sendMessage(MessageFormatter.info(I18n.text(
                            "Current Rank: " + rankTitle,
                            "현재 계급: " + rankTitle)));
                });
            });
            return true;
        }

        sender.sendMessage(MessageFormatter.info(I18n.text(
                "Usage: /imperial verify | /imperial info | /imperial language <en|ko>",
                "사용법: /imperial verify (인증) | /imperial info (정보) | /imperial language <en|ko>")));
        return true;
    }

    @Override
    public @Nullable List<String> onTabComplete(@NotNull CommandSender sender,
                                                @NotNull Command command,
                                                @NotNull String alias,
                                                @NotNull String[] args) {
        if (args.length == 1) {
            return List.of("verify", "info", "language");
        }
        if (args.length == 2) {
            String first = args[0].toLowerCase(Locale.ROOT);
            if (first.equals("language") || first.equals("lang") || first.equals("언어")) {
                return List.of("en", "ko");
            }
        }
        return List.of();
    }
}
