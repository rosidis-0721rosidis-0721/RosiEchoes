package cn.rosidis.echoes;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;

import org.bukkit.*;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.*;
import org.bukkit.event.inventory.*;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.*;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.Plugin;
import org.bukkit.plugin.java.JavaPlugin;

import java.lang.reflect.Method;
import java.time.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;
import java.util.logging.Level;

/** All game state and payments run on the player's scheduler. Sites are read-only. */
public final class RosiEchoes extends JavaPlugin implements Listener {
    private final Sessions sessions = new Sessions();
    private final Map<UUID, Long> next = new ConcurrentHashMap<>();
    private final List<Offer> market = new ArrayList<>();

    private record Offer(Material item, int price) {}

    private NamespacedKey key;
    private YamlConfiguration settings;
    private int cap, memory, event;
    private ZoneId zone;
    private Plugin structures;
    private Method at;
    private AutoCloseable page;

    @Override
    public void onEnable() {
        try {
            var file = PublicLayout.open(getDataFolder().toPath()).resolve("config/echoes.yml");
            PublicLayout.installDefault(file, getResource("config.yml"));
            settings = new YamlConfiguration();
            settings.load(file.toFile());
            try (var defaults =
                    new java.io.InputStreamReader(
                            Objects.requireNonNull(getResource("config.yml")),
                            java.nio.charset.StandardCharsets.UTF_8)) {
                settings.setDefaults(YamlConfiguration.loadConfiguration(defaults));
            }
        } catch (java.io.IOException | org.bukkit.configuration.InvalidConfigurationException ex) {
            throw new IllegalStateException("Failed to initialize RosiEchoes storage", ex);
        }
        key = new NamespacedKey(this, "points_v1");
        zone = ZoneId.of(settings.getString("zone", "UTC"));
        cap = setting("daily-points", 16, 0, 1000);
        memory = setting("memory-points", 8, 0, 1000);
        event = setting("event-points", 4, 0, 1000);
        var shop = settings.getConfigurationSection("shop");
        if (shop != null)
            for (String name : shop.getKeys(false)) {
                var item = Material.valueOf(name);
                int price = shop.getInt(name);
                if (!item.isItem()
                        || item.isAir()
                        || item == Material.ELYTRA
                        || price < 1
                        || price > Ledger.MAXIMUM
                        || market.size() >= 21)
                    throw new IllegalArgumentException("Invalid shop item " + name);
                market.add(new Offer(item, price));
            }
        var pm = getServer().getPluginManager();
        pm.registerEvents(this, this);
        structures = pm.getPlugin("RosiStructGPT");
        if (structures != null && structures.isEnabled()) {
            try {
                at = structures.getClass().getMethod("encounterAtV1", Location.class);
            } catch (ReflectiveOperationException ex) {
                getLogger().warning("Missing encounterAtV1. Memory trials disabled.");
            }
        }
        Plugin journal = pm.getPlugin("RosiCodex");
        if (journal != null && journal.isEnabled()) {
            try {
                var register =
                        journal.getClass()
                                .getMethod(
                                        "registerPageV1",
                                        Plugin.class,
                                        Material.class,
                                        String.class,
                                        Consumer.class);
                page =
                        (AutoCloseable)
                                register.invoke(
                                        journal,
                                        this,
                                        Material.ECHO_SHARD,
                                        "异闻 · 追忆 · 商店",
                                        (Consumer<Player>) (p -> menu(p, false)));
            } catch (ReflectiveOperationException | ClassCastException failure) {
                getLogger().warning("Journal page unavailable. Use /rosiechoes.");
            }
        }
        registerCommand(
                "rosiechoes",
                List.of("echoes"),
                (source, args) -> {
                    var sender = source.getSender();
                    String action = args.length == 0 ? "menu" : args[0].toLowerCase(Locale.ROOT);
                    if (action.equals("status") || !(sender instanceof Player p)) {
                        if (sender.isOp() || sender.hasPermission("rosiechoes.admin"))
                            sender.sendMessage(
                                    "RosiEchoes · 追忆 "
                                            + (at != null)
                                            + " · 图鉴入口 "
                                            + (page != null)
                                            + " · 商品 "
                                            + market.size());
                        else sender.sendMessage("需要管理权限。");
                        return;
                    }
                    p.getScheduler()
                            .run(
                                    this,
                                    t -> {
                                        if (!p.isOnline()) return;
                                        switch (action) {
                                            case "memory", "追忆" -> begin(p, true);
                                            case "event", "异闻" -> begin(p, false);
                                            case "shop", "商店" -> menu(p, true);
                                            case "leave", "退出" -> {
                                                if (sessions.finish(
                                                        sessions.active(p.getUniqueId())))
                                                    p.sendMessage("本次活动已结束。");
                                            }
                                            default -> menu(p, false);
                                        }
                                    },
                                    null);
                });
        int minutes = setting("invite-minutes", 30, 0, 1440);
        if (minutes > 0) {
            long period = minutes * 1200L;
            getServer()
                    .getGlobalRegionScheduler()
                    .runAtFixedRate(
                            this,
                            t -> {
                                for (var player : Bukkit.getOnlinePlayers())
                                    player.getScheduler()
                                            .run(
                                                    this,
                                                    job -> {
                                                        if (eligible(player)
                                                                && sessions.active(
                                                                                player
                                                                                        .getUniqueId())
                                                                        == null
                                                                && canEarn(player, null))
                                                            player.sendMessage(
                                                                    Component.text(
                                                                                    "附近出现异闻  · "
                                                                                        + " 点击追踪",
                                                                                    NamedTextColor
                                                                                            .AQUA)
                                                                            .clickEvent(
                                                                                    net.kyori
                                                                                            .adventure
                                                                                            .text
                                                                                            .event
                                                                                            .ClickEvent
                                                                                            .runCommand(
                                                                                                    "/rosiechoes"
                                                                                                        + " event")));
                                                    },
                                                    null);
                            },
                            period,
                            period);
        }
    }

    private int setting(String id, int defaultValue, int lo, int hi) {
        int n = settings.getInt(id, defaultValue);
        if (n < lo || n > hi) throw new IllegalArgumentException(id);
        return n;
    }

    @Override
    public void onDisable() {
        sessions.clear();
        next.clear();
        if (page != null)
            try {
                page.close();
            } catch (Exception err) {
                getLogger().log(Level.WARNING, "Unregister", err);
            }
    }

    @EventHandler
    public void quit(PlayerQuitEvent e) {
        var id = e.getPlayer().getUniqueId();
        sessions.finish(sessions.active(id));
        next.remove(id);
    }

    private static boolean eligible(Player p) {
        return p.isOnline()
                && !p.isDead()
                && !p.isInsideVehicle()
                && !p.isFlying()
                && (p.getGameMode() == GameMode.SURVIVAL || p.getGameMode() == GameMode.ADVENTURE);
    }

    private Ledger read(Player p) {
        try {
            var data = p.getPersistentDataContainer();
            if (data.has(key) && !data.has(key, PersistentDataType.STRING))
                throw new IllegalArgumentException("Wrong ledger type");
            return Ledger.read(
                    data.get(key, PersistentDataType.STRING), LocalDate.now(zone).toEpochDay());
        } catch (IllegalArgumentException bad) {
            p.sendMessage("积分记录无法读取，已停止交易，请联系管理员。");
            return null;
        }
    }

    private void write(Player p, Ledger data) {
        p.getPersistentDataContainer().set(key, PersistentDataType.STRING, data.encode());
    }

    private boolean canEarn(Player p, String site) {
        var record = read(p);
        return record != null && record.award(site, site == null ? event : memory, cap) != record;
    }

    private void grant(Player p, String site) {
        var before = read(p);
        if (before == null) return;
        var after = before.award(site, site == null ? event : memory, cap);
        if (after != before) write(p, after);
        p.sendMessage(
                "完成 · 积分 +" + (after.balance() - before.balance()) + " · 余额 " + after.balance());
    }

    @SuppressWarnings("unchecked")
    private Sessions.Site site(Player p) {
        if (at == null || !structures.isEnabled()) return null;
        try {
            var info = (Map<String, String>) at.invoke(structures, p.getLocation());
            return Sessions.Site.parse(info, p.getWorld().getUID());
        } catch (ReflectiveOperationException | RuntimeException ex) {
            getLogger().log(Level.WARNING, "Encounter lookup unavailable", ex);
            return null;
        }
    }

    private void begin(Player p, boolean memoryTrial) {
        if (!eligible(p)) {
            p.sendMessage("请在生存或冒险模式下步行参加。");
            return;
        }
        var where = memoryTrial ? site(p) : null;
        if (memoryTrial && where == null) {
            p.sendMessage("请站在已通关、当前没有复召的挑战场地内。");
            return;
        }
        UUID user = p.getUniqueId();
        long now = System.nanoTime();
        if (now < next.getOrDefault(user, Long.MIN_VALUE)) {
            p.sendMessage("请稍后再试。");
            return;
        }
        String id = where == null ? null : where.id();
        var ticket = sessions.begin(user, id);
        if (ticket == null) {
            p.sendMessage("你或场地已有进行中的活动。");
            return;
        }
        next.put(user, now + 5_000_000_000L);
        if (!canEarn(p, id)) p.sendMessage("本次仅练习，不再发放积分。");
        int variant = memoryTrial ? ThreadLocalRandom.current().nextInt(1, 3) : 0;
        String hint =
                switch (variant) {
                    case 1 -> "回忆偏差 · 逆行。抵达第四处后按原路返回。";
                    case 2 -> "回忆偏差 · 分影。蓝色是真身，避开紫色虚影。";
                    default -> "世界异闻 · 追逐浮光。";
                };
        p.closeInventory();
        p.sendMessage(hint + " 转身对准蓝色光点，潜行保持一秒。用 /echoes leave 退出。");
        var origin = p.getEyeLocation();
        var route = Sessions.route(variant, ThreadLocalRandom.current());
        var round = new Trial(p, ticket, where, origin, route, variant, canEarn(p, id));
        try {
            var task =
                    p.getScheduler()
                            .runAtFixedRate(
                                    this,
                                    t -> {
                                        try {
                                            if (!round.step()) t.cancel();
                                        } catch (RuntimeException | LinkageError ex) {
                                            sessions.finish(ticket);
                                            t.cancel();
                                            getLogger().log(Level.WARNING, "Trial", ex);
                                        }
                                    },
                                    () -> sessions.finish(ticket),
                                    5,
                                    5);
            if (task == null) sessions.finish(ticket);
        } catch (RuntimeException err) {
            sessions.finish(ticket);
            throw err;
        }
    }

    private final class Trial {
        final Player p;
        final Sessions.Ticket ticket;
        final Sessions.Site where;
        final Location origin;
        final int[] route;
        final int variant;
        final boolean rewarding;
        int time, hold, step;

        Trial(
                Player p,
                Sessions.Ticket ticket,
                Sessions.Site where,
                Location origin,
                int[] route,
                int variant,
                boolean rewarding) {
            this.p = p;
            this.ticket = ticket;
            this.where = where;
            this.origin = origin;
            this.route = route;
            this.variant = variant;
            this.rewarding = rewarding;
        }

        boolean stop(String reason) {
            if (sessions.finish(ticket) && p.isOnline()) p.sendMessage(reason);
            return false;
        }

        Location dot(int quadrant, boolean real) {
            double angle = quadrant * Math.PI / 2 + Math.toRadians(origin.getYaw());
            double d = 2.4;
            var target =
                    origin.clone()
                            .add(
                                    -Math.sin(angle) * d,
                                    Math.sin(time * .055) * .15,
                                    Math.cos(angle) * d);
            var ink = new Particle.DustOptions(real ? Color.AQUA : Color.PURPLE, 1.5f);
            p.spawnParticle(Particle.DUST, target, real ? 10 : 5, .11, .11, .11, 0, ink);
            for (int i = 0; i < 6; i++) {
                double a = i * Math.PI / 3 + time * .08;
                p.spawnParticle(
                        Particle.DUST,
                        target.getX() + .36 * Math.cos(a) * Math.cos(angle),
                        target.getY() + .36 * Math.sin(a),
                        target.getZ() + .36 * Math.cos(a) * Math.sin(angle),
                        1,
                        0,
                        0,
                        0,
                        0,
                        ink);
            }
            if (real) p.spawnParticle(Particle.END_ROD, target, 2, .08, .08, .08, .005);
            return target;
        }

        boolean step() {
            if (!ticket.equals(sessions.active(ticket.user()))) return false;
            time += 5;
            if (!eligible(p)
                    || p.getWorld() != origin.getWorld()
                    || p.getEyeLocation().distanceSquared(origin) > 64)
                return stop("离开活动范围，本次已结束。");
            if (time > 1200) return stop("时间到，可以重新尝试。");
            if (where != null && !where.equals(site(p))) return stop("场地已变化或已离场，追忆结束。");
            Location mark = dot(route[step], true), eye = p.getEyeLocation();
            if (variant == 2) dot((route[step] + 2) % 4, false);
            var delta = mark.toVector().subtract(eye.toVector());
            double facing =
                    delta.lengthSquared() < .01 ? 1 : eye.getDirection().dot(delta.normalize());
            boolean aimed = facing > .967;
            hold = aimed && p.isSneaking() ? hold + 5 : 0;
            String tip =
                    aimed
                            ? "按住潜行"
                            : (facing < -.6
                                    ? "向后转"
                                    : eye.getDirection().crossProduct(delta).getY() > 0
                                            ? "向左转"
                                            : "向右转");
            p.sendActionBar(
                    Component.text(
                            (step + 1)
                                    + " / "
                                    + route.length
                                    + "   ·   "
                                    + tip
                                    + "   "
                                    + hold * 5
                                    + "%   ·   "
                                    + (1200 - time + 19) / 20
                                    + " 秒",
                            NamedTextColor.AQUA));
            if (hold < 20) return true;
            hold = 0;
            step++;
            p.playSound(p.getLocation(), Sound.BLOCK_AMETHYST_BLOCK_CHIME, .55f, 1f + step * .09f);
            if (step < route.length) return true;
            if (sessions.finish(ticket)) {
                if (rewarding) grant(p, ticket.site());
                else p.sendMessage("练习完成。");
            }
            return false;
        }
    }

    private static final class Page implements InventoryHolder {
        final UUID user;
        final boolean shop;
        final Inventory inventory;
        final AtomicBoolean handled = new AtomicBoolean();

        Page(UUID user, boolean shop) {
            this.shop = shop;
            this.user = user;
            inventory =
                    Bukkit.createInventory(
                            this,
                            45,
                            Component.text(
                                    shop ? "回响 · 积分商店" : "回响 · 旅途", NamedTextColor.DARK_GRAY));
        }

        @Override
        public Inventory getInventory() {
            return inventory;
        }

        void put(int slot, Material icon, String title, String... lines) {
            var item = new ItemStack(icon);
            var meta = item.getItemMeta();
            meta.displayName(Component.text(title, NamedTextColor.GOLD));
            meta.lore(
                    Arrays.stream(lines)
                            .map(s -> (Component) Component.text(s, NamedTextColor.GRAY))
                            .toList());
            item.setItemMeta(meta);
            inventory.setItem(slot, item);
        }
    }

    static int slot(int i) {
        return 10 + i / 7 * 9 + i % 7;
    }

    private void menu(Player player, boolean shop) {
        var ledger = read(player);
        if (ledger == null) return;
        var view = new Page(player.getUniqueId(), shop);
        view.put(
                4,
                Material.SUNFLOWER,
                "积分 " + ledger.balance(),
                "今日已获得 " + ledger.earned() + " / " + cap,
                "活动积分每日限额按 " + zone.getId() + " 重置");
        if (shop) {
            for (int i = 0; i < market.size(); i++) {
                var offer = market.get(i);
                view.put(
                        slot(i),
                        offer.item(),
                        offer.item().name(),
                        "每份 1 件 · " + offer.price() + " 积分",
                        "左键兑换，请留一个空位");
            }
            if (market.isEmpty()) view.put(22, Material.PAPER, "商店暂无商品");
        } else {
            view.put(
                    19,
                    Material.SPYGLASS,
                    "世界异闻",
                    "跟随蓝色浮光，潜行锁定",
                    "每天最多两次奖励 · 每次 " + event + " 积分",
                    "左键开始，为自己留出转身空间");
            if (at != null && structures.isEnabled())
                view.put(
                        22,
                        Material.ECHO_SHARD,
                        "原址追忆",
                        "在已通关的原址挑战回忆偏差",
                        "每处每天一次奖励 · 每次 " + memory + " 积分",
                        "同一场地只允许一场");
            view.put(25, Material.EMERALD, "积分商店", "左键浏览可兑换的原版物品");
            if (sessions.active(player.getUniqueId()) != null)
                view.put(31, Material.BARRIER, "退出本次活动");
        }
        view.put(40, Material.BOOK, shop ? "返回" : page == null ? "关闭" : "返回图鉴");
        player.openInventory(view.inventory);
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void drag(InventoryDragEvent e) {
        if (e.getView().getTopInventory().getHolder(false) instanceof Page) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void click(InventoryClickEvent e) {
        if (!(e.getView().getTopInventory().getHolder(false) instanceof Page view)) return;
        boolean denied = e.isCancelled();
        e.setCancelled(true);
        if (denied
                || e.getClick() != ClickType.LEFT
                || !(e.getWhoClicked() instanceof Player p)
                || !view.user.equals(p.getUniqueId())) return;
        int index = e.getRawSlot();
        if (index < 0
                || index >= 45
                || view.inventory.getItem(index) == null
                || !view.handled.compareAndSet(false, true)) return;
        p.getScheduler()
                .run(
                        this,
                        t -> {
                            try {
                                if (!p.isOnline()
                                        || p.getOpenInventory().getTopInventory().getHolder(false)
                                                != view) return;
                                if (index == 40) {
                                    if (view.shop) menu(p, false);
                                    else {
                                        p.closeInventory();
                                        if (page != null) p.performCommand("codex");
                                    }
                                    return;
                                }
                                if (view.shop) {
                                    for (int i = 0; i < market.size(); i++)
                                        if (slot(i) == index) {
                                            redeem(p, market.get(i));
                                            menu(p, true);
                                            return;
                                        }
                                } else
                                    switch (index) {
                                        case 19 -> begin(p, false);
                                        case 22 -> begin(p, true);
                                        case 25 -> menu(p, true);
                                        case 31 -> {
                                            sessions.finish(sessions.active(p.getUniqueId()));
                                            p.closeInventory();
                                        }
                                    }
                            } finally {
                                view.handled.set(false);
                            }
                        },
                        null);
    }

    private void redeem(Player p, Offer offer) {
        if (!eligible(p)) {
            p.sendMessage("请使用生存或冒险模式。");
            return;
        }
        var ledger = read(p);
        if (ledger == null) return;
        if (ledger.balance() < offer.price()) {
            p.sendMessage("积分不足。");
            return;
        }
        var inventory = p.getInventory();
        int empty = inventory.firstEmpty();
        if (empty < 0 || empty >= inventory.getStorageContents().length) {
            p.sendMessage("请在背包内留一个空位。");
            return;
        }
        var item = new ItemStack(offer.item(), 1);
        write(p, ledger.pay(offer.price()));
        try {
            inventory.setItem(empty, item);
        } catch (RuntimeException fail) {
            write(p, ledger);
            throw fail;
        }
        p.sendMessage("兑换成功 · " + offer.item() + " × 1");
    }
}
