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
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.plugin.RegisteredServiceProvider;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

public final class TopMoney extends JavaPlugin {
    private record Entry(UUID id, String name, double money) {}

    private Economy economy;
    private List<Entry> top = List.of();

    @Override
    public void onEnable() {
        RegisteredServiceProvider<Economy> provider =
                getServer().getServicesManager().getRegistration(Economy.class);
        if (provider == null) {
            getLogger().severe("No economy plugin found (install EssentialsX for example).");
            getServer().getPluginManager().disablePlugin(this);
            return;
        }
        economy = provider.getProvider();
        // Refresh the list every 60 seconds
        getServer().getScheduler().runTaskTimer(this, this::refresh, 40L, 20L * 60);
    }

    private void refresh() {
        List<Entry> list = new ArrayList<>();
        for (OfflinePlayer p : Bukkit.getOfflinePlayers()) {
            if (p.getName() != null) {
                list.add(new Entry(p.getUniqueId(), p.getName(), economy.getBalance(p)));
            }
        }
        list.sort(Comparator.comparingDouble(Entry::money).reversed());
        top = List.copyOf(list.subList(0, Math.min(50, list.size())));
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (sender instanceof Player player) {
            open(player, 10);
        }
        return true;
    }

    private void open(Player player, int limit) {
        List<DialogBody> rows = new ArrayList<>();
        for (int i = 0; i < Math.min(limit, top.size()); i++) {
            Entry e = top.get(i);
            NamedTextColor color = i == 0 ? NamedTextColor.YELLOW
                    : i == 2 ? NamedTextColor.GOLD
                    : NamedTextColor.WHITE;
            Component line = Component.text("#" + (i + 1) + " ", color)
                    .append(Component.object(ObjectContents.playerHead(e.id())).color(NamedTextColor.WHITE))
                    .append(Component.text(" " + e.name(), color))
                    .append(Component.text(" - ", NamedTextColor.DARK_GRAY))
                    .append(Component.text("$ ", NamedTextColor.GREEN))
                    .append(Component.text(format(e.money()), NamedTextColor.WHITE));
            rows.add(DialogBody.plainMessage(line, 300));
        }

        boolean hasMore = limit < top.size();
        ActionButton button = ActionButton.builder(Component.text(hasMore ? "View More" : "Close"))
                .width(200)
                .action(hasMore ? DialogAction.customClick((view, audience) -> {
                    if (audience instanceof Player p) open(p, 50);
                }, ClickCallback.Options.builder().uses(1).build()) : null)
                .build();

        Dialog dialog = Dialog.create(factory -> factory.empty()
                .base(DialogBase.builder(Component.text("Top Money")).body(rows).build())
                .type(DialogType.notice(button)));
        player.showDialog(dialog);
    }

    private static String format(double value) {
        String[] units = {"", "K", "M", "B", "T"};
        int unit = 0;
        while (Math.abs(value) >= 1000 && unit < units.length - 1) {
            value /= 1000;
            unit++;
        }
        return String.format(Locale.US, "%.1f%s", value, units[unit]);
    }
}
