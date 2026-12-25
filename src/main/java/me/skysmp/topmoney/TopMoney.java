package me.skysmp.topmoney;

import io.papermc.paper.dialog.Dialog;
import io.papermc.paper.registry.data.dialog.ActionButton;
import io.papermc.paper.registry.data.dialog.DialogBase;
import io.papermc.paper.registry.data.dialog.action.DialogAction;
import io.papermc.paper.registry.data.dialog.body.DialogBody;
import io.papermc.paper.registry.data.dialog.type.DialogType;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickCallback;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.object.ObjectContents;
import net.milkbowl.vault.economy.Economy;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.Statistic;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.plugin.RegisteredServiceProvider;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.ToDoubleFunction;

public final class TopMoney extends JavaPlugin {
    private record Entry(UUID id, String name, double money, int kills, int deaths) {}

    private enum Board {
        MONEY("Top Money", Entry::money),
        KILLS("Top Kills", e -> e.kills()),
        DEATHS("Top Deaths", e -> e.deaths());

        final String title;
        final ToDoubleFunction<Entry> value;

        Board(String title, ToDoubleFunction<Entry> value) {
            this.title = title;
            this.value = value;
        }
    }

    private final Map<UUID, Entry> data = new HashMap<>();
    private final ArrayDeque<OfflinePlayer> queue = new ArrayDeque<>();

    @Override
    public void onEnable() {
        // Online players: every 5 seconds
        getServer().getScheduler().runTaskTimer(this,
                () -> Bukkit.getOnlinePlayers().forEach(this::update), 20L, 100L);
        // Everyone (offline too): every 5 minutes
        getServer().getScheduler().runTaskTimer(this, () -> {
            if (queue.isEmpty()) queue.addAll(List.of(Bukkit.getOfflinePlayers()));
        }, 40L, 20L * 300);
        // A few offline players per tick, to avoid lag
        getServer().getScheduler().runTaskTimer(this, () -> {
            for (int i = 0; i < 10 && !queue.isEmpty(); i++) update(queue.poll());
        }, 41L, 1L);
    }

    // Looked up each time, so plugin load order does not matter
    private Economy economy() {
        if (getServer().getPluginManager().getPlugin("Vault") == null) return null;
        RegisteredServiceProvider<Economy> provider =
                getServer().getServicesManager().getRegistration(Economy.class);
        return provider == null ? null : provider.getProvider();
    }

    private void update(OfflinePlayer p) {
        String name = p.getName();
        if (name == null) return;
        Economy eco = economy();
        data.put(p.getUniqueId(), new Entry(p.getUniqueId(), name,
                eco == null ? 0 : eco.getBalance(p),
                p.getStatistic(Statistic.PLAYER_KILLS),
                p.getStatistic(Statistic.DEATHS)));
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (sender instanceof Player player) openMenu(player);
        return true;
    }

    private ActionButton button(String text, Consumer<Player> click) {
        return ActionButton.builder(Component.text(text))
                .width(200)
                .action(DialogAction.customClick((view, audience) -> {
                    if (audience instanceof Player p) {
                        getServer().getScheduler().runTask(this, () -> click.accept(p));
                    }
                }, ClickCallback.Options.builder().uses(1).build()))
                .build();
    }

    private void openMenu(Player player) {
        List<ActionButton> buttons = List.of(
                button("Money", p -> openBoard(p, Board.MONEY, 10)),
                button("Kills", p -> openBoard(p, Board.KILLS, 10)),
                button("Deaths", p -> openBoard(p, Board.DEATHS, 10)));
        Dialog dialog = Dialog.create(factory -> factory.empty()
                .base(DialogBase.builder(Component.text("Leaderboard")).build())
                .type(DialogType.multiAction(buttons).columns(1).build()));
        player.showDialog(dialog);
    }

    private void openBoard(Player player, Board board, int limit) {
        if (board == Board.MONEY && economy() == null) {
            player.sendMessage(Component.text("No economy plugin found (Vault + EssentialsX).", NamedTextColor.RED));
            return;
        }
        update(player);
        List<Entry> top = new ArrayList<>(data.values());
        top.sort(Comparator.comparingDouble(board.value).reversed());

        List<DialogBody> rows = new ArrayList<>();
        for (int i = 0; i < Math.min(limit, top.size()); i++) {
            Entry e = top.get(i);
            NamedTextColor color = i == 0 ? NamedTextColor.YELLOW
                    : i == 1 ? NamedTextColor.GRAY
                    : i == 2 ? NamedTextColor.GOLD
                    : NamedTextColor.WHITE;
            String value = format(board.value.applyAsDouble(e), board == Board.MONEY);
            Component line = Component.text("#" + (i + 1) + " ", color)
                    .append(Component.object(ObjectContents.playerHead(e.id())).color(NamedTextColor.WHITE))
                    .append(Component.text(" " + e.name(), color))
                    .append(Component.text(" - ", NamedTextColor.DARK_GRAY))
                    .append(Component.text(board == Board.MONEY ? "$ " : "", NamedTextColor.GREEN))
                    .append(Component.text(value, NamedTextColor.WHITE));
            rows.add(DialogBody.plainMessage(line, 300));
        }

        List<ActionButton> buttons = new ArrayList<>();
        if (limit < 50 && top.size() > limit) {
            buttons.add(button("View More", p -> openBoard(p, board, 50)));
        }
        buttons.add(button("Refresh", p -> openBoard(p, board, limit)));
        buttons.add(button("Back", this::openMenu));

        Dialog dialog = Dialog.create(factory -> factory.empty()
                .base(DialogBase.builder(Component.text(board.title)).body(rows).build())
                .type(DialogType.multiAction(buttons).columns(1).build()));
        player.showDialog(dialog);
    }

    private static String format(double value, boolean money) {
        if (!money) return String.valueOf((long) value);
        String[] units = {"", "K", "M", "B", "T"};
        int unit = 0;
        while (Math.abs(value) >= 1000 && unit < units.length - 1) {
            value /= 1000;
            unit++;
        }
        return String.format(Locale.US, "%.1f%s", value, units[unit]);
    }
}
