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
import pet.imperial.system.util.MessageFormatter;

import java.util.List;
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
        if (!(sender instanceof Player player)) {
            sender.sendMessage(MessageFormatter.error("이 명령어는 플레이어만 사용할 수 있습니다."));
            return true;
        }

        if (args.length == 0) {
            player.sendMessage(MessageFormatter.info("사용법: /제국 인증 | /제국 정보"));
            return true;
        }

        String sub = args[0].trim();
        if (sub.equalsIgnoreCase("인증") || sub.equalsIgnoreCase("verify")) {
            UUID uuid = player.getUniqueId();
            String name = player.getName();
            if (!plugin.getConfigManager().isRequireGameCode()) {
                player.sendMessage(MessageFormatter.info("현재 코드 없이 바로 연동됩니다. 접속한 상태로 Discord에서 ")
                        .append(Component.text("!마크 " + name, TextColor.color(0xFFD166), TextDecoration.BOLD))
                        .append(Component.text(" 를 입력하세요.", NamedTextColor.WHITE)));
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
                    player.sendMessage(MessageFormatter.success("일회용 인증 코드가 발급되었습니다."));
                    player.sendMessage(
                            MessageFormatter.info("Discord에서 ")
                                    .append(Component.text("!마크 " + name + " " + result.codeOrError(),
                                            TextColor.color(0xFFD166), TextDecoration.BOLD))
                                    .append(Component.text(" 를 입력하세요.", NamedTextColor.WHITE))
                    );
                    player.sendMessage(MessageFormatter.warn("유효기간: " + result.expirationMinutes() + "분 · 1회 사용 가능 · 타인에게 공유하지 마세요."));
                });
            });
            return true;
        }

        if (sub.equalsIgnoreCase("정보") || sub.equalsIgnoreCase("info") || sub.equalsIgnoreCase("status")) {
            UUID uuid = player.getUniqueId();
            Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
                Optional<PlayerRecord> recordOpt = playerRepository.findByUuid(uuid);
                ImperialState state = plugin.getImperialRepository().getState();
                Bukkit.getScheduler().runTask(plugin, () -> {
                    if (!player.isOnline()) {
                        return;
                    }
                    if (recordOpt.isEmpty()) {
                        player.sendMessage(MessageFormatter.warn("아직 제국 기록이 없습니다. 잠시 후 다시 시도하세요."));
                        return;
                    }
                    PlayerRecord rec = recordOpt.get();
                    String rankTitle = rec.verified()
                            ? MessageFormatter.formatRankTitle(rec.rank(), state.tsarGeneration())
                            : "미인증 (연동 필요)";
                    player.sendMessage(MessageFormatter.info("계정: " + rec.minecraftName() + " | 상태: " + (rec.verified() ? "인증 완료" : "미인증")));
                    player.sendMessage(MessageFormatter.info("현재 계급: " + rankTitle));
                });
            });
            return true;
        }

        player.sendMessage(MessageFormatter.info("사용법: /제국 인증 | /제국 정보"));
        return true;
    }

    @Override
    public @Nullable List<String> onTabComplete(@NotNull CommandSender sender,
                                                @NotNull Command command,
                                                @NotNull String alias,
                                                @NotNull String[] args) {
        if (args.length == 1) {
            return List.of("인증", "정보");
        }
        return List.of();
    }
}
