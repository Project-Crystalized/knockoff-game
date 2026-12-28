package gg.knockoff.game;

import com.fastasyncworldedit.core.Fawe;
import com.github.retrooper.packetevents.event.PacketListener;
import com.github.retrooper.packetevents.event.PacketSendEvent;
import com.github.retrooper.packetevents.protocol.entity.data.EntityData;
import com.github.retrooper.packetevents.protocol.entity.data.EntityDataTypes;
import com.github.retrooper.packetevents.protocol.packettype.PacketType;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerEntityMetadata;
import com.sk89q.worldedit.EditSession;
import com.sk89q.worldedit.WorldEdit;
import com.sk89q.worldedit.bukkit.BukkitAdapter;
import com.sk89q.worldedit.function.pattern.RandomPattern;
import com.sk89q.worldedit.math.BlockVector3;
import com.sk89q.worldedit.regions.CuboidRegion;
import com.sk89q.worldedit.regions.Region;
import com.sk89q.worldedit.world.block.BlockState;
import gg.crystalized.lobby.Achievement;
import gg.crystalized.lobby.App;
import gg.crystalized.lobby.InventoryManager;
import gg.crystalized.lobby.LevelManager;
import gg.knockoff.game.CustomEntities.MapParticles;
import gg.knockoff.game.hazards.*;
import io.papermc.paper.entity.LookAnchor;
import io.papermc.paper.world.WeatheringCopperState;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextColor;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.title.Title;
import org.bukkit.*;
import org.bukkit.attribute.Attribute;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.data.BlockData;
import org.bukkit.block.data.Directional;
import org.bukkit.block.data.SideChaining;
import org.bukkit.block.data.type.NoteBlock;
import org.bukkit.block.data.type.Shelf;
import org.bukkit.entity.*;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.inventory.meta.BlockDataMeta;
import org.bukkit.inventory.meta.BlockStateMeta;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.LeatherArmorMeta;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.Vector;
import org.geysermc.floodgate.api.FloodgateApi;

import javax.print.DocFlavor;
import java.time.Duration;
import java.util.*;
import java.util.logging.Level;

import static net.kyori.adventure.text.Component.text;
import static net.kyori.adventure.text.Component.translatable;
import static net.kyori.adventure.text.format.NamedTextColor.*;

public class GameManager { //I honestly think this entire class could be optimised because of how long it is
    public static List<PlayerData> playerDatas;
    public Teams teams;
    public HazardsManager hazards;
    public static List<Block> blocksCrystallizing = new ArrayList<>();
    public static List<MapParticles> particles = new ArrayList<>();
    //keeps track of player placed blocks, as players can built out of the map limiter now, it is quite important.
    public static final Set<Block> playerPlacdBlocks = new HashSet<>();
    //The blocks which were spawned when the spawning platform appered
    public static final Set<Block> spawnPlatformBlocks = new HashSet<>();

    public static int SectionPlaceLocationX = 1000;
    public static int SectionPlaceLocationY = 0;
    public static int SectionPlaceLocationZ = 1000;
    public static int LastSectionPlaceLocationX = -1000;
    public static int LastSectionPlaceLocationY = 0;
    public static int LastSectionPlaceLocationZ = -1000;
    public ArrayList<String> PlayerList = new ArrayList<String>();
    public static GameState state = GameState.GAME;
    public static boolean showdownModeEnabled = false;
    public static boolean showdownModeStarted = false; //This is enabled when its effects actually start, above checks if its enabled in config.
    public static boolean mapMoving = false;

    //Keeps track of all the breaking/crystalizing tasks for blocks, to be able to cancel them.
    //This was added as now every default player block has some form of decay and hazards needs to still effect them
    public static final Map<Block, BukkitTask> breakingAndCrystalizingCrystalsTasks = new HashMap<>();

    public enum GameTypes {
        StanderedSolos,
        StanderedDuos,
        StanderedTrios,
        StanderedSquads,
        Custom,

        SplitPlayerCountInHalf,
    }

    //public static String GameType = "Solo";
    public static GameTypes GameType;
    public static mapDirections plannedDirection = mapDirections.undecided;
    public static MapSpeedPhases mapSpeedPhase = MapSpeedPhases.one;
    private static int switchMapPhaseIn; //counting down until 0

    public static int Round = 0;
    public static int RoundCounter = 0;

    public enum mapDirections{
        undecided,
        EAST,
        SOUTH,
        WEST,
    }

    public enum MapSpeedPhases{
        one(60, 2, false, 4 * 20, 3 * 20),
        two(50, 2, false, 4 * 20, 3 * 20), //after 2 islands
        three(40, 2, false, 3 * 20, 2 * 20), //after another 2 islands etc

        //TODO change island despawn times here
        overtime_1(30, 2, true, 3 * 20, 2 * 20),
        overtime_2(25, 2, true, 3 * 20, 2 * 20),
        overtime_3(20, 2, true, 30, 35),
        overtime_4(15, 2, true, 20, 30),
        overtime_5(10, 3, true, 15, 20),
        overtime_6(7, 3, true, 9, 9),
        ;

        int maxTime;
        int halfTime;
        int switchToNextPhaseIn; //in Islands, if (2 or whatever this int is) islands pass, switch values in code
        boolean isOvertime;
        int decaydelay;
        int decayperiod;

        MapSpeedPhases(int maxTime, int switchIn, boolean isOvertime, int decaydelay, int decayperiod) {
            this.maxTime = maxTime;
            this.halfTime = maxTime/2;
            this.switchToNextPhaseIn = switchIn;
            this.isOvertime = isOvertime;
            this.decaydelay = decaydelay;
            this.decayperiod = decayperiod;
        }
    }

    public GameManager(GameTypes type) {//Start of the game
        knockoff.getInstance().reloadConfig();
        Bukkit.getServer().sendMessage(translatable("crystalized.game.knockoff.chat.start"));
        state = GameState.GAME;
        //changed all old world refences to the correct game world dimension
        for (Entity e : knockoff.getInstance().getGameWorld().getEntities()) {
            if (e instanceof TextDisplay) {
                e.remove();
            }
        }
        GameType = type;

        PlayerList.clear();
        teams = new Teams(GameType);
        showdownModeStarted = false;
        mapSpeedPhase = MapSpeedPhases.one;

        // Sets the target area to air to prevent previous game's sections to interfere with the current game
        // Could be optimised, Filling all this in 1 go and/or in larger spaces causes your server to most likely go out of memory or not respond for a good while
        // Plus this lags the server anyway
        Bukkit.getLogger().log(Level.INFO, "Making room for knockoff map, This may lag your server depending on how good it is");
        com.sk89q.worldedit.world.World world = BukkitAdapter.adapt(knockoff.getInstance().getGameWorld());
        CuboidRegion selection = new CuboidRegion(world, BlockVector3.at(1100, -30, 1100), BlockVector3.at(1000, 40, 1000));
        try (EditSession editSession = WorldEdit.getInstance().getEditSessionFactory().getEditSession(world, -1)) {
            RandomPattern pat = new RandomPattern();
            BlockState air = BukkitAdapter.adapt(Material.AIR.createBlockData());
            pat.add(air, 1);
            editSession.setBlocks((Region) selection, pat);
        }  catch (Exception e) {
            Bukkit.getLogger().log(Level.SEVERE, "[GAMEMANAGER] Exception occured within the worldedit API:");
            e.printStackTrace();
        }

        MapManager.placeNewSection();

        //so that it adds the ellemental effects to the list as well
        //Moved while figuring out the hazard command issue, should be safer here, after teams are created and first map is placed
        hazards = new HazardsManager();

        //Init PlayerData synchronously (after teams/map are placed, same position as the old deferred runnable).
        //Doing it here instead of a runTaskLater keeps playerDatas non-null during construction, so map-gen
        //damage events (EntityDamageEvent -> getPlayerData) can't NPE on a still-null list.
        playerDatas = new ArrayList<PlayerData>();
        for (Player player : Bukkit.getOnlinePlayers()) {
            playerDatas.add(new PlayerData(player));
        }
        //makes sure player placed blcoks are cleared at the start of the game, before players are spawned.
        playerPlacdBlocks.clear();
        spawnPlatformBlocks.clear();
        SetupFirstSpawns();

        for (Player p : Bukkit.getOnlinePlayers()) {
            p.getInventory().clear();
            for (Player player : Bukkit.getOnlinePlayers()) {
                player.unlistPlayer(p);
            }
            PlayerList.add(p.getName());
            //Border is created here. But due to a delay before teleporting needs adjusting, to players new positon
            WorldBorder PlayerBorder = Bukkit.getServer().createWorldBorder();
            p.setWorldBorder(PlayerBorder);
            PlayerBorder.setCenter(p.getX() + 0.5, p.getZ() + 0.5);
            PlayerBorder.setSize(3);

            GiveTeamItems(p);
            if (Teams.GetPlayerTeam(p).equals("spectator")) {
                setSpectator(p);
            } else {
                p.setGameMode(GameMode.ADVENTURE);
                //now happens after teleportation, as it was messing with the teleportation to game dimension
                //CustomPlayerNametags.CustomPlayerNametags(p);
            }
            ScoreboardManager.SetPlayerScoreboard(p);
            Teams.SetPlayerDisplayNames(p);
            p.setSneaking(true);
            p.setSneaking(false);
        }
        TeamStatus.Init();
        Round = 1;
        if (knockoff.getInstance().getConfig().getBoolean("other.disable-overtime")) {
            RoundCounter = 30;
        } else {
            RoundCounter = 60;
        }
        switchMapPhaseIn = mapSpeedPhase.switchToNextPhaseIn;

        if (knockoff.getInstance().getConfig().getBoolean("other.showdown")) {
            if (Bukkit.getOnlinePlayers().size() < 2) {
                Bukkit.getServer().sendMessage(text("Showdown mode disabled due to player size."));
            } else {
                showdownModeEnabled = true;
            }
        }

        new BukkitRunnable() {
            int timer = 0;
            public void run() {
                switch (timer) {
                    case 7:
                        for (Player player : Bukkit.getOnlinePlayers()) {
                            player.showTitle(Title.title(translatable("crystalized.game.knockoff.go").color(GOLD), text(" "),
                                    Title.Times.times(Duration.ofMillis(0), Duration.ofSeconds(1), Duration.ofSeconds(1))));
                            player.playSound(player, "crystalized:effect.countdown_end", 50, 1);
                            WorldBorder wb = player.getWorldBorder();
                            if (wb != null) {
                                wb.reset();
                            }
                        }
                        StartGameLoop();
                        cancel();
                        break;
                    case 6:
                        for (Player player : Bukkit.getOnlinePlayers()) {
                            player.showTitle(Title.title(translatable("crystalized.game.generic.startingin").color(GREEN), text("3 2 ").color(GRAY)
                                            .append(text("1").color(RED))
                                    ,Title.Times.times(Duration.ofMillis(0), Duration.ofSeconds(1), Duration.ofSeconds(1))));
                            player.playSound(player, "crystalized:effect.countdown", 50, 1);
                        }
                        break;
                    case 5:
                        for (Player player : Bukkit.getOnlinePlayers()) {
                            player.showTitle(Title.title(translatable("crystalized.game.generic.startingin").color(GREEN), text("3").color(GRAY)
                                            .append(text(" 2").color(RED))
                                            .append(text(" 1").color(GRAY))
                                    ,Title.Times.times(Duration.ofMillis(0), Duration.ofSeconds(1), Duration.ofSeconds(1))));
                            player.playSound(player, "crystalized:effect.countdown", 50, 1);
                        }
                        break;
                    case 4:
                        for (Player player : Bukkit.getOnlinePlayers()) {
                            player.showTitle(Title.title(translatable("crystalized.game.generic.startingin").color(GREEN), text("3").color(RED)
                                            .append(text(" 2 1").color(GRAY))
                                    ,Title.Times.times(Duration.ofMillis(0), Duration.ofSeconds(1), Duration.ofSeconds(1))));
                            player.playSound(player, "crystalized:effect.countdown", 50, 1);
                        }
                        break;
                    case 1:
                        for (Player p : Bukkit.getOnlinePlayers()) {
                            PlayerData pd = getPlayerData(p);
                            if (pd == null) continue;
                            p.getAttribute(Attribute.MAX_HEALTH).setBaseValue(pd.getLives() * 2);
                        }
                        break;
                }
                timer++;
            }
        }.runTaskTimer(knockoff.getInstance(), 1 ,20);

        new BukkitRunnable() {
            int timer = 7 * 20;
            public void run() {
                timer--;
                if (timer == 0) {
                    cancel();
                }
            }
        }.runTaskTimer(knockoff.getInstance(), 1, 1);

        new BukkitRunnable() {
            public void run() {
                for (Player p : Bukkit.getOnlinePlayers()) {
                    if (knockoff.getInstance().gameManager == null) {
                        cancel();
                        return;
                    }
                    if (knockoff.getInstance().gameManager != null) {
                        TabMenu.SendTabMenu(p);
                    }
                }
            }
        }.runTaskTimer(knockoff.getInstance(), 1 ,5);

    }

    public static void setSpectator(Player p){
        p.getPersistentDataContainer().remove(Teams.TEAM_KEY);
        p.addPotionEffect(new PotionEffect(PotionEffectType.HUNGER, PotionEffect.INFINITE_DURATION, 0, false, false, true));
        p.setGameMode(GameMode.ADVENTURE);
        p.getInventory().clear();
        p.setInvisible(true);
        p.setAllowFlight(true);
        p.setFlying(true);
        p.setCollidable(false);
        InventoryManager.giveLobbyItems(p);
        p.getInventory().setItem(App.BackToHub.slot, App.BackToHub.build());
        p.getInventory().setItem(App.Requeue.slot, App.Requeue.build());
        p.getInventory().setItem(6, new ItemStack(Material.COMPASS));

        for (Player player : Bukkit.getOnlinePlayers()) {
            //skips itself
            if (player.equals(p)) {
                continue;
            }
            //No players will see the spectators except the spectator.
            player.hidePlayer(knockoff.getInstance(), p);

        }
    }

    public static void unsetSpectator(Player p){
        p.getInventory().clear();
        p.setInvisible(false);
        p.setAllowFlight(false);
        p.setFlying(false);
        p.setCollidable(true);
        for (Player player : Bukkit.getOnlinePlayers()) {
            player.showPlayer(knockoff.getInstance(), p);
        }
    }

    private void StartGameLoop() {
        for (Player p : Bukkit.getOnlinePlayers()) {
            if (!Teams.GetPlayerTeam(p).equals("spectator")) {
                p.setGameMode(GameMode.SURVIVAL);
            } else {
                setSpectator(p);
                PlayerData pd = getPlayerData(p);
                if (pd == null) continue;
                pd.isEliminated = true;
                pd.lives = 0;
            }
        }

        new BukkitRunnable() {
            public void run() {
                if (knockoff.getInstance().gameManager == null) {
                    cancel();
                    return;
                }
                if (knockoff.getInstance().DevMode) {
                    Round = 0;
                    RoundCounter = 0;
                    cancel();
                }

                GameManager.RoundCounter--;

                //mapSwap warning if enabled
                if (RoundCounter == mapSpeedPhase.halfTime + 10 && state == GameState.GAME &&
                        knockoff.getInstance().mapdata.isMapSwapEnabled && !mapSpeedPhase.isOvertime) {
                    Bukkit.getServer().sendMessage(
                            translatable("crystalized.game.knockoff.hazard.shape.disapper_in_10").color(GOLD)
                                    .append(translatable("crystalized.game.knockoff.hazard.shape.move_to").color(RED))
                                    .append(translatable("crystalized.game.knockoff.hazard.shape.crying_obsidian").color(DARK_PURPLE))
                    );
                    Bukkit.getServer().showTitle(Title.title(translatable("Map Disappearing").color(GOLD),
                            translatable("crystalized.game.knockoff.hazard.shape.move_to").color(RED).append(translatable("crystalized.game.knockoff.hazard.shape.crying_obsidian").color(DARK_PURPLE)),
                            Title.Times.times(Duration.ofMillis(0), Duration.ofSeconds(4), Duration.ofMillis(500)))
                    );
                    Bukkit.getScheduler().runTaskLater(knockoff.getInstance(), () -> {
                        for (Player p : Bukkit.getOnlinePlayers()) {
                            p.playSound(p, "minecraft:block.trial_spawner.about_to_spawn_item", 5, 0.75f);
                        }
                    }, 8 * 20);
                }
                //powerup spawn / mapSwap if enabled
                if (RoundCounter == mapSpeedPhase.halfTime && state == GameState.GAME) {
                    if (knockoff.getInstance().mapdata.isMapSwapEnabled && !mapSpeedPhase.isOvertime) {
                        MapManager.mapSwap();
                    } else {
                        for (Player p : Bukkit.getOnlinePlayers()) {
                            p.playSound(p, "minecraft:block.note_block.pling", 50, 2);
                        }
                        Server s = Bukkit.getServer();
                        FloodgateApi floodgateapi = FloodgateApi.getInstance();
                        for (Player p : Bukkit.getOnlinePlayers()) {
                            if (floodgateapi.isFloodgatePlayer(p.getUniqueId())) {
                                p.sendMessage(text("-".repeat(40)));
                            } else {
                                p.sendMessage(text(" ".repeat(55)).decoration(TextDecoration.STRIKETHROUGH,  true));
                            }
                        }

                        if (mapSpeedPhase.isOvertime) {
                            s.sendMessage(text(" "));
                            s.sendMessage(translatable("crystalized.game.knockoff.chat.powerup").color(DARK_AQUA));
                            s.sendMessage(text(" "));
                            SpawnRandomPowerup(null);
                        }
                        else {
                            s.sendMessage(text(" "));
                            s.sendMessage(translatable("crystalized.game.knockoff.chat.powerup2").color(DARK_AQUA));
                            s.sendMessage(text(" "));
                            SpawnRandomPowerup(null);
                            SpawnRandomPowerup(null);
                        }
                        for (Player p : Bukkit.getOnlinePlayers()) {
                            if (floodgateapi.isFloodgatePlayer(p.getUniqueId())) {
                                p.sendMessage(text("-".repeat(40)));
                            } else {
                                p.sendMessage(text(" ".repeat(55)).decoration(TextDecoration.STRIKETHROUGH,  true));
                            }
                        }
                    }
                }

                //showdown mode checks
                if (TeamStatus.getAliveTeams().size() == 2 && showdownModeEnabled) {
                    startShowdown();
                    cancel();
                }
                if (showdownModeStarted) {
                    cancel();
                }

                //map particles
                if (RoundCounter == 9 && state == GameState.GAME && !showdownModeStarted) {
                    particles.clear();
                    plannedDirection = mapDirections.undecided;
                    MapData md = knockoff.getInstance().mapdata;
                    for (int i = 0; i < 8; i++) {
                        particles.add(new MapParticles(new Location(knockoff.getInstance().getGameWorld(),
                                knockoff.getInstance().getRandomNumber(SectionPlaceLocationX, md.getCurrentXLength()),
                                knockoff.getInstance().getRandomNumber(md.getCurrentYLength() - 7, md.getCurrentYLength() + 2),
                                knockoff.getInstance().getRandomNumber(SectionPlaceLocationZ, md.getCurrentZLength()))
                        ));
                    }
                }
                if (RoundCounter == 5 && state == GameState.GAME && !showdownModeStarted) {
                    decideMapDirection();
                }

                //move map particles & map movement
                if (RoundCounter == 0 && state == GameState.GAME && !showdownModeStarted) {
                    if (!knockoff.getInstance().getConfig().getBoolean("tourneys.manual_map_movement")) {
                        GameManager.CloneNewMapSection();
                        if (!knockoff.getInstance().getConfig().getBoolean("other.disable-overtime")) {
                            switchMapPhaseIn--;
                            if (switchMapPhaseIn == 0 || switchMapPhaseIn < 0) {
                                switchMapPhase();
                            }
                            RoundCounter = mapSpeedPhase.maxTime;
                        } else {
                            RoundCounter = 60;
                        }
                        Round++;

                        for (MapParticles mp : particles) {
                            mp.isMoving = true;
                        }
                        new BukkitRunnable() {
                            public void run() {
                                SpawnRandomPowerup(null);
                                cancel();
                            }
                        }.runTaskTimer(knockoff.getInstance(), 5, 1);
                    }
                }
            }
        }.runTaskTimer(knockoff.getInstance(), 0 ,20);

        new BukkitRunnable() {
            public void run() {
                for (Player p : Bukkit.getOnlinePlayers()) {
                    PlayerData pd = getPlayerData(p);
                    if (pd == null) continue;
                    if (knockoff.getInstance().gameManager == null) {
                        cancel();
                        return;
                    }
                    //Counts towards custom magma damage, so it would not be continuse
                    if (pd.magmaDamageCooldown > 0) {
                        pd.magmaDamageCooldown--;
                    }
                    if (p.getLocation().clone().add(0,-1,0).getBlock().getType().equals(Material.MANGROVE_LEAVES)) {
                        if (p.getGameMode().equals(GameMode.SURVIVAL)) {
                            p.addPotionEffect(new PotionEffect(PotionEffectType.POISON, 5 * 20, 0, false,
                                    true, true));
                        }
                    }

                    Location loc = p.getLocation();
                    if (MapManager.isInsideCurrentSection(loc)) {
                        //rests it when rentered the current section, will become true when old section is fully deleted
                        pd.onlyUseCurrentSectionForBuildDistance = false;
                    }
                    if (MapManager.isInsideDecayingSection(loc)) {
                        p.showTitle(Title.title(
                                text(" "),
                                //translatable("crystalized.game.knockoff.chat.movetosafety2").color(RED),
                                text(getMapArrowToMid(p) + " ").append(translatable("crystalized.game.knockoff.chat.movetosafety2").color(RED)).append(text(" " + getMapArrowToMid(p))),
                                Title.Times.times(Duration.ofMillis(0), Duration.ofSeconds(1), Duration.ofMillis(0)))
                        );
                    }

                    //for water sprout hazard
                    if (p.isInWater()) {
                        pd.percent++;
                    }
                }
            }
        }.runTaskTimer(knockoff.getInstance(), 0, 1);

        //TODO clean this shit up this is a mess
        new BukkitRunnable() {
            public void run() {
                //Should stop this bukkitrunnable once the game ends
                if (knockoff.getInstance().gameManager == null) {
                    cancel();
                    return;
                }

                for (Player p : Bukkit.getOnlinePlayers()) {
                    if (p.getLocation().getY() < -20 && state != GameState.END) {//instantly kills the player when they get knocked into the void
                        Location loc = new Location(knockoff.getInstance().getGameWorld(), knockoff.getInstance().mapdata.getCurrentMiddleXLength(), knockoff.getInstance().mapdata.getCurrentMiddleYLength() + 10, knockoff.getInstance().mapdata.getCurrentMiddleZLength());
                        p.teleport(loc);
                        if (p.getGameMode().equals(GameMode.SURVIVAL)) {
                            p.setHealth(0);
                        }
                    }
                }
                for (Entity e : knockoff.getInstance().getGameWorld().getEntities()) {
                    if (e instanceof Item) {
                        if (((Item) e).getItemStack().getType().equals(Material.COAL)) {
                            if (!((Item) e).getItemStack().getItemMeta().hasItemModel()) {
                                e.remove();
                            }
                            //do nothing, material.coal and wind charges is powerups so we dont clear them
                            //TODO this might become a mess
                        } else if (
                                ((Item) e).getItemStack().getType().equals(Material.WIND_CHARGE)
                                        || ((Item) e).getItemStack().equals(KnockoffItem.BoxingGlove)
                                        || ((Item) e).getItemStack().equals(KnockoffItem.TrialChamberHazardKey)
                                        || ((Item) e).getItemStack().equals(KnockoffItem.TrialChamberMace)
                        ) {

                        } else {
                            e.remove();
                        }
                    } else if (e.getLocation().getY() < -20) {
                        if (e instanceof Breeze) {
                            MapData md = knockoff.getInstance().mapdata;
                            e.teleport(new Location(knockoff.getInstance().getGameWorld(),
                                    md.getCurrentMiddleXLength() + knockoff.getInstance().getRandomNumber(-5, 5),
                                    md.CurrentYLength,
                                    md.getCurrentMiddleZLength() + knockoff.getInstance().getRandomNumber(-5, 5)
                                    )
                            );
                        }
                    }
                }
            }
        }.runTaskTimer(knockoff.getInstance(), 0 ,1);
    }

    public static void StartEndGame(String WinningTeam, TeamData td) {
        state = GameState.END;
        for (Iterator<PlayerData> it = playerDatas.iterator(); it.hasNext(); ) {
            PlayerData pd = it.next();
            if (pd.playerObject == null) {
                continue;
            }
            if (!pd.isParticipant) {
                it.remove();
            }
        }
        for (Player player : Bukkit.getOnlinePlayers()) {
            if (GameManager.GameType.equals(GameTypes.StanderedSolos)) {
                Player lastPlayer = Bukkit.getPlayer(Teams.get_team_from_string(WinningTeam).getFirst());

                try {
                    LevelManager.giveExperience(lastPlayer, 5);
                    LevelManager.giveMoney(lastPlayer, 20);
                } catch (NoClassDefFoundError e) {}

                player.showTitle(Title.title(
                        lastPlayer.displayName(),
                        translatable("crystalized.game.knockoff.win").color(YELLOW),
                        Title.Times.times(Duration.ofMillis(250), Duration.ofSeconds(5), Duration.ofMillis(1000)))
                );
                player.sendMessage(lastPlayer.displayName().append(text(" ")).append(translatable("crystalized.game.knockoff.win").color(YELLOW)));
            } else {
                player.showTitle(Title.title(
                        text(td.symbol).append(translatable("crystalized.game.generic.team." + td.name).color(TextColor.color(td.color.asRGB()))).append(text(td.symbol)),
                        translatable("crystalized.game.knockoff.win").color(YELLOW),
                        Title.Times.times(Duration.ofMillis(250), Duration.ofSeconds(5), Duration.ofMillis(1000)))
                );
                player.sendMessage(
                        text(td.symbol).append(translatable("crystalized.game.generic.team." + td.name).color(TextColor.color(td.color.asRGB()))).append(text(td.symbol))
                                .append(text(" ")).append(translatable("crystalized.game.knockoff.win").color(YELLOW))
                );
                if(td.name.equals(Teams.GetPlayerTeam(player)) && !knockoff.getInstance().gameManager.getPlayerData(player).isEliminated){
                    try {
                        LevelManager.giveExperience(player, 5);
                        LevelManager.giveMoney(player, 20);
                    } catch (NoClassDefFoundError e) {}
                }
            }
            if (Teams.GetPlayerTeam(player).equals(td.name)) {
                player.playSound(player, "crystalized:effect.ls_game_won", 50, 1);

                //achievement shit x2, 2 achievements here guys holy moly
								try {
                	Achievement.getAchievement("ko_win", player).setProgress(100);
                	PlayerData pd2 = knockoff.getInstance().gameManager.getPlayerData(player);
                	if (pd2 != null && pd2.lives == 5) {
                    	Achievement.getAchievement("ko_flawlesswin", player).setProgress(100);
                	}
                	if (pd2 != null && pd2.kills == 0 && !pd2.isEliminated) {
                    	Achievement.getAchievement("ko_pacifist", player).setProgress(100);
                	}
								} catch (NoClassDefFoundError e) {}
            } else {
                player.playSound(player, "crystalized:effect.ls_game_lost", 50, 1);
            }
        }
        KnockoffDatabase.save_game(WinningTeam);
        new BukkitRunnable() {
            int timer = 0;
            FloodgateApi floodgateapi = FloodgateApi.getInstance();

            public void run() {

                switch (timer) {
                    case 2:
                        Collections.sort(playerDatas, new PlayerDataComparator());
                        Collections.reverse(playerDatas);
                        for (Player p : Bukkit.getOnlinePlayers()) {
                            if (floodgateapi.isFloodgatePlayer(p.getUniqueId())) {
                                p.sendMessage(text("-".repeat(40)).color(GOLD));
                            } else {
                                p.sendMessage(text(" ".repeat(55)).color(GOLD).decoration(TextDecoration.STRIKETHROUGH,  true));
                            }
                            if (knockoff.getInstance().mapdata.extras.podiumEnabled) {
                                int[] i = knockoff.getInstance().mapdata.extras.podiumTP;
                                p.teleport(new Location(knockoff.getInstance().getGameWorld(), i[0], i[1], i[2], i[3], i[4]));
                                setSpectator(p);
                            }
                        }
                        Bukkit.getServer().sendMessage(text("")
                                .append(text("\n").append(translatable("crystalized.game.knockoff.name").color(GOLD)).append(text(" \uE108").color(WHITE)))
                                .append(text("\n").append(translatable("crystalized.game.generic.gameresults").color(BLUE)))
                        );
                        if (!playerDatas.isEmpty()) {
                            PlayerData first = playerDatas.getFirst();
                            Player p = first.playerObject;
                            if (p != null && knockoff.getInstance().mapdata.extras.podiumEnabled) {
                                int[] i = knockoff.getInstance().mapdata.extras.podium1st;
                                p.teleport(new Location(knockoff.getInstance().getGameWorld(), i[0], i[1], i[2], i[3], i[4]));
                            }
                            Bukkit.getServer().sendMessage(text("   1st. ")
                                    .append(text(first.player)).color(GREEN).append(text(" ".repeat(20 - first.player.length())))
                                    .append(text("" + first.kills))
                            );
                        }
                        if (playerDatas.size() > 1) {
                            PlayerData second = playerDatas.get(1);
                            Player p = second.playerObject;
                            if (p != null && knockoff.getInstance().mapdata.extras.podiumEnabled) {
                                int[] i = knockoff.getInstance().mapdata.extras.podium2nd;
                                p.teleport(new Location(knockoff.getInstance().getGameWorld(), i[0], i[1], i[2], i[3], i[4]));
                            }
                            Bukkit.getServer().sendMessage(text("   2nd. ")
                                    .append(text(second.player)).color(YELLOW).append(text(" ".repeat(20 - second.player.length())))
                                    .append(text("" + second.kills))
                            );
                        }
                        if (playerDatas.size() > 2) {
                            PlayerData third = playerDatas.get(2);
                            Player p = third.playerObject;
                            if (p != null && knockoff.getInstance().mapdata.extras.podiumEnabled) {
                                int[] i = knockoff.getInstance().mapdata.extras.podium3rd;
                                p.teleport(new Location(knockoff.getInstance().getGameWorld(), i[0], i[1], i[2], i[3], i[4]));
                            }
                            Bukkit.getServer().sendMessage(text("   3rd. ")
                                    .append(text(third.player)).color(YELLOW).append(text(" ".repeat(20 - third.player.length())))
                                    .append(text("" + third.kills))
                            );
                        }

                        for (Player p : Bukkit.getOnlinePlayers()) {
                            if (knockoff.getInstance().mapdata.extras.podiumEnabled) {
                                p.getInventory().clear();
                                p.setGameMode(GameMode.SURVIVAL);
                                unsetSpectator(p);
                            }

                            if (floodgateapi.isFloodgatePlayer(p.getUniqueId())) {
                                p.sendMessage(text("-".repeat(40)).color(GOLD));
                            } else {
                                p.sendMessage(text(" ".repeat(55)).color(GOLD).decoration(TextDecoration.STRIKETHROUGH,  true));
                            }
                        }
                        break;
                    case 12, 13, 14:
                        for (Player player : Bukkit.getOnlinePlayers()) {
                            player.playSound(player, "minecraft:block.note_block.hat", SoundCategory.MASTER,50, 1); //TODO placeholder sound
                        }
                        break;
                    case 15:
                        ForceEndGame();
                        cancel();
                        break;
                }
                timer++;
            }
        }.runTaskTimer(knockoff.getInstance(), 20,20);
    }
    //The new force end game similiar to crystal blitz, so it can delete the current game dimension and recreate it.
    //also gives the option to kick the player or not for self hosters.
    public static void ForceEndGame() {
        knockoff plugin = knockoff.getInstance();
        GameManager oldGameManager = plugin.gameManager;
        //gets it from config
        boolean kickPlayersAtGameEnd  = plugin.getConfig().getBoolean("kick_players_at_game_end");
        World sourceWorld = plugin.getSourceWorld();
        //gets where it should spawn the player in the source world
        Location queueSpawn = plugin.mapdata.get_que_spawn(sourceWorld);
        for (Player p : Bukkit.getOnlinePlayers()) {
            p.getPersistentDataContainer().remove(Teams.TEAM_KEY);
            //Removes nametags/passengers befor teleporting to the game dimension as teleportation can't happen if it has any to another dimension
            for (Entity passenger : new ArrayList<>(p.getPassengers())) {
                p.removePassenger(passenger);
                passenger.remove();
            }
            p.leaveVehicle();
            p.setFallDistance(0);
            p.getInventory().clear();
            //unsets spectator before kicking/sending back to main world.
            unsetSpectator(p);
            //kicks players and gives the crystalizied awards. Needs to kick to move back to main lobby.
            if (kickPlayersAtGameEnd ) {
                // FixMe send players back to lobby (Moved to only when kicking players)
                //This causes a bug where players stay on too long, so a new game starts and everything becomes bugged
                /*
				ByteArrayDataOutput out = ByteStreams.newDataOutput();
				out.writeUTF("Connect");
				out.writeUTF("lobby");
				for (Player p : Bukkit.getOnlinePlayers()) {
						p.sendPluginMessage(knockoff.getInstance(), "crystalized:main", out.toByteArray());
				}
                */
                p.kick(text(""));
                continue;
            }
            //For self hosting teleports player back to main world
            p.setGameMode(GameMode.ADVENTURE);
            boolean succesfullTelportation = p.teleport(queueSpawn);

            if (!succesfullTelportation) {
                plugin.getLogger().warning("Failed to return " + p.getName() + " to the waiting world!"
                );
            }
            //Resets the score board
            ScoreboardManager.SetPlayerScoreboard(p);
        }
        //This is the option clean up before deleting the dimension
        World gameWorld = plugin.getGameWorld();
        if (gameWorld != null){
            for (Entity e : gameWorld.getEntities()) {
                if (e instanceof TextDisplay || e instanceof WindCharge || e instanceof BreezeWindCharge) {
                    e.remove();
                }
            }

        }
        //canceles all the crystalizing tasks
        for (BukkitTask task : breakingAndCrystalizingCrystalsTasks.values()) {
            task.cancel();
        }
        breakingAndCrystalizingCrystalsTasks.clear();
        //cleares them from memory
        blocksCrystallizing.clear();
        particles.clear();
        showdownBlockList.clear();
        playerPlacdBlocks.clear();
        spawnPlatformBlocks.clear();
        //resets section locations to default values
        SectionPlaceLocationX = 1000;
        SectionPlaceLocationY = 0;
        SectionPlaceLocationZ = 1000;
        LastSectionPlaceLocationX = -1000;
        LastSectionPlaceLocationY = 0;
        LastSectionPlaceLocationZ = -1000;
        //clears the teams and hazards
        if (oldGameManager != null) {
            oldGameManager.teams = null;
            oldGameManager.hazards = null;
        }
        //The game has ended
        plugin.gameManager = null;
        //Waits until next tick to reset the dimension
        Bukkit.getScheduler().runTask(plugin, () -> {
            if (!plugin.worldManager.destroyGameWorld()) {
                plugin.getLogger().severe("Failed to destroy the game world!");
                return;
            }
            if (!plugin.worldManager.createGameWorld()) {
                plugin.getLogger().severe("Failed to prepare the game world for the next game!");
                return;
            }
            plugin.setupWorldRules(plugin.getGameWorld());
            //when sussesfull should log that the next game is ready
            plugin.getLogger().info("knockoff game finished. System is ready for the next game.");
        });
        //Resets the players tab view and score board for the waiting world.
        if (!kickPlayersAtGameEnd ) {
            for (Player p : Bukkit.getOnlinePlayers()) {
                for (Player other : Bukkit.getOnlinePlayers()) {
                    p.listPlayer(other);
                }
                new QueueScoreBoard(p);
                p.sendPlayerListHeaderAndFooter(
                        // Header
                        text("\n")
                                .append(text("Crystalized: ").color(NamedTextColor.LIGHT_PURPLE)
                                        .append(text("Knockoff").color(NamedTextColor.GOLD)))
                                .append(text("\n")),

                        // Footer
                        translatable(
                                "crystalized.game.knockoff.chat.report_bugs")
                                .append(text("\n https://github.com/Project-Crystalized ").color(NamedTextColor.GRAY)));
                p.clearActivePotionEffects();
                p.addPotionEffect(new PotionEffect(PotionEffectType.HUNGER, PotionEffect.INFINITE_DURATION, 1, false, false, true));
                p.addPotionEffect(new PotionEffect(PotionEffectType.RESISTANCE, PotionEffect.INFINITE_DURATION, 255, false, false, false));
                //resets health to default
                p.getAttribute(Attribute.MAX_HEALTH).setBaseValue(20);
                p.setHealth(20);
            }
        }
    }

    public static void GiveTeamItems(Player player) {
        TeamData td = TeamData.get_team_data(Teams.GetPlayerTeam(player));
        PlayerInventory inv = player.getInventory();

        //for debugging
        //Bukkit.getLogger().log(Level.INFO, "[GAMEMANAGER] Player " + player.getName() + "Is in Team " + Teams.GetPlayerTeam(player));

        if (!Teams.GetPlayerTeam(player).equals("spectator")) {
            //sets to the block to match the team material now. So that transition is less noticable.
            inv.setChestplate(colorArmor(td.color, new ItemStack(Material.LEATHER_CHESTPLATE)));
            inv.setLeggings(colorArmor(td.color, new ItemStack(Material.LEATHER_LEGGINGS)));
            inv.setBoots(colorArmor(td.color, new ItemStack(Material.LEATHER_BOOTS)));
            player.getInventory().addItem(createTeamBlock(td));
        }
    }

    private static ItemStack createTeamBlock(TeamData td) {
        ItemStack item = new ItemStack(td.blockMaterial, 64);
        ItemMeta im = item.getItemMeta();
        im.setItemModel(td.item_model);
        im.itemName(translatable("crystalized.item.nexusblock.name"));
        List<Component> lore = new ArrayList<>();
        lore.add(translatable("crystalized.item.nexusblock.desc").color(DARK_GRAY));
        lore.add(translatable("crystalized.item.nexusblock.desc2").color(DARK_GRAY));
        im.lore(lore);
        PersistentDataContainer pdc = im.getPersistentDataContainer();
        pdc.set(new NamespacedKey("knockoff", "iscrystal"), PersistentDataType.BOOLEAN, true);
        Directional placedAs = (Directional) td.blockMaterial.createBlockData();
        placedAs.setFacing(td.facing);
        ((BlockDataMeta) im).setBlockData(placedAs);
        item.setItemMeta(im);
        return item;
    }

    // Self-heal: if a player lost their team blocks (e.g. placed into a container), give a fresh stack on respawn.
    public static void giveMissingTeamBlocks(Player player) {
        String team = Teams.GetPlayerTeam(player);
        if (team == null || team.equals("spectator")) {
            return;
        }
        TeamData td = TeamData.get_team_data(team);
        if (td == null) {
            return;
        }
        ItemStack teamBlock = createTeamBlock(td);
        for (ItemStack item : player.getInventory().getContents()) {
            if (item != null && item.isSimilar(teamBlock)) {
                return;
            }
        }
        player.getInventory().addItem(teamBlock);
    }

    private static ItemStack colorArmor(Color c, ItemStack i) {
        LeatherArmorMeta lam = (LeatherArmorMeta) i.getItemMeta();
        lam.setColor(c);
        lam.setUnbreakable(true);
        i.setItemMeta(lam);
        return i;
    }

    public PlayerData getPlayerData(Player p) {
        if (playerDatas == null) return null;
        for (PlayerData pd : playerDatas) {
            if (pd.player.equals(p.getName())) {
                return pd;
            }
        }
        return null;
    }

    // Marks a player as eliminated when they disconnect, so their PlayerData isn't
    // left in a stale "alive" state while they're away (which could let them win or
    // get mis-ranked). Rejoin makes them a spectator, but the data is set here.
    public void markPlayerDisconnected(String playerName) {
        if (playerDatas == null) return;
        for (PlayerData pd : playerDatas) {
            if (pd.player.equals(playerName)) {
                markEliminated(pd);
                return;
            }
        }
    }

    private void markEliminated(PlayerData pd) {
        pd.isEliminated = true;
        pd.isPlayerDead = true;
        pd.lives = 0;
    }

    // Registers a player who joins mid-game as a spectator.
    public void addSpectator(Player p) {
        Teams.spectator.add(p.getName());

        //Reuse the existing PlayerData if the player already has one (e.g. left mid-game and rejoined).
        //Creating a duplicate would leave the original (non-eliminated) entry in playerDatas, which
        //getPlayerData returns first, making them count as "alive" on the spectator team and win the game.
        PlayerData pd = getPlayerData(p);
        if (pd == null) {
            pd = new PlayerData(p);
            //Pure spectator who never played this game - don't rank them in the results.
            pd.isParticipant = false;
            playerDatas.add(pd);
        }
        markEliminated(pd);
        p.getInventory().clear();
        p.clearActivePotionEffects();
        p.teleport(knockoff.getInstance().mapdata.get_que_spawn(knockoff.getInstance().getGameWorld()));

        WorldBorder PlayerBorder = Bukkit.getServer().createWorldBorder();
        p.setWorldBorder(PlayerBorder);
        PlayerBorder.setCenter(p.getX() + 0.5, p.getZ() + 0.5);
        PlayerBorder.setSize(3);
        setSpectator(p);

        Bukkit.getLogger().info("[Knockoff] " + p.getName() + " joined mid-game as a spectator.");
    }


    @SuppressWarnings("deprication") //FAWE has deprecation notices from WorldEdit that's printed in console when compiled
    private static void SetupFirstSpawns() {
        MapData md = knockoff.getInstance().mapdata;
        int offset = md.currentSection.getAsJsonObject().get("spawn_offset").getAsInt();

        //TODO recoment and uncoment if the fix won't work - Mish
        //Works

        new BukkitRunnable() {
            public void run() {
                for (TeamData td : Teams.team_datas_without_spectator) {
                    knockoff.getInstance().gameManager.spawnSpawnPlatformAndTP(Teams.get_team_from_string(td.name), 10 * 20, true);
                }
                cancel();
            } //Due to delay border needs to be adjusted after tp
        }.runTaskTimer(knockoff.getInstance(), 10, 1);


        //Everything below has been commented as requsted, uncomment to go back to the old way
    }
    
    void spawnSpawnPlatformAndTP(List<String> players, int breakDelay, boolean setBorder) {
        if (players.isEmpty()) {
            return;
        }
        Player firstPlayer = Bukkit.getPlayerExact(players.get(0));
        if (firstPlayer == null) {
            return;
        }
        String team = Teams.GetPlayerTeam(firstPlayer);

        Location middleLoc = null;
        int attempts = 0;
        while (attempts < 1000) {
            attempts++;
            int x = knockoff.getInstance().getRandomNumber(GameManager.SectionPlaceLocationX - 5, knockoff.getInstance().mapdata.getCurrentXLength() + 5);
            //elevated the spawning area
            int y = knockoff.getInstance().mapdata.getCurrentMiddleYLength() + knockoff.getInstance().getRandomNumber(2, 8);
            int z = knockoff.getInstance().getRandomNumber(GameManager.SectionPlaceLocationZ - 5, knockoff.getInstance().mapdata.getCurrentZLength() + 5);
            Location candidate = new Location(knockoff.getInstance().getGameWorld(), x + 0.5, y, z + 0.5);

            boolean tooClose = false;
            for (Player p : Bukkit.getOnlinePlayers()) {
                //Not able to compare distance between diffrent dimensions
                if (!p.getWorld().equals(candidate.getWorld())) {
                    continue;
                }
                if (p.getLocation().distance(candidate) < 10) {
                    tooClose = true;
                    break;
                }
            }
            if (tooClose) continue;

            if (!hasNearbyTerrain(candidate)) continue;
            //player should not sufficate anymore.
            if (!hasClearSpawnPlatformSpace(candidate)) continue;

            middleLoc = candidate;
            break;
        }

        if (middleLoc == null) {
            middleLoc = new Location(knockoff.getInstance().getGameWorld(),
                    knockoff.getInstance().mapdata.getCurrentMiddleXLength() + 0.5,
                    knockoff.getInstance().mapdata.getCurrentMiddleYLength(),
                    knockoff.getInstance().mapdata.getCurrentMiddleZLength() + 0.5);
        }

        List<Block> tempBlockList = new ArrayList<>();
        tempBlockList.add(middleLoc.getBlock());
        tempBlockList.add(middleLoc.clone().add(1, 0, 0).getBlock());
        tempBlockList.add(middleLoc.clone().add(-1, 0, 0).getBlock());
        tempBlockList.add(middleLoc.clone().add(0, 0, 1).getBlock());
        tempBlockList.add(middleLoc.clone().add(1, 0, 1).getBlock());
        tempBlockList.add(middleLoc.clone().add(-1, 0, 1).getBlock());
        tempBlockList.add(middleLoc.clone().add(0, 0, -1).getBlock());
        tempBlockList.add(middleLoc.clone().add(1, 0, -1).getBlock());
        tempBlockList.add(middleLoc.clone().add(-1, 0, -1).getBlock());

        for (Block b : tempBlockList) {
            applyTeamStyle(b, team);
            //keeps track of spawn platform breaks so they don't break immiditely on map swap or dissaper under people etc.
            spawnPlatformBlocks.add(b);
            startBreakingCrystal(b, breakDelay, knockoff.getInstance().getRandomNumber(20, 30), false);
        }

        Location ploc = new Location(knockoff.getInstance().getGameWorld(), middleLoc.getX(), middleLoc.getY() + 2, middleLoc.getZ());
        for (String s : players) {
            Player p = Bukkit.getPlayerExact(s);
            if (p == null || !p.isOnline()) {
                Bukkit.getLogger().warning("Can't teleport the player of name: " + s + " due to them being offline or not existing.");
                continue;
            }
            //Removes nametags/passengers befor teleporting to the game dimension as teleportation can't happen if it has any to another dimension
            for (Entity passenger : new ArrayList<>(p.getPassengers())) {
                p.removePassenger(passenger);
                passenger.remove();
            }
            //ensures that not in vechicle either
            p.leaveVehicle();
            p.setFallDistance(0);
            //when sussesfully teleported gives the custom tags
            boolean succesfullTeleport = p.teleport(ploc);
            if (succesfullTeleport && !Teams.GetPlayerTeam(p).equals("spectator")) {
                CustomPlayerNametags.CustomPlayerNametags(p);
            }

            Bukkit.getLogger().info("Teleported " + p.getName() + " to world: " + ploc.getWorld().getKey() + "sussesfully? : " + succesfullTeleport);

            if (setBorder) {
                WorldBorder startingBorder = p.getWorldBorder();
                if (startingBorder != null) {
                    startingBorder.setCenter(ploc.getX(), ploc.getZ());
                    startingBorder.setSize(3);
                    startingBorder.setWarningDistance(0);
                }
            }
            p.lookAt(knockoff.getInstance().mapdata.getCurrentMiddleXLength(),
                    knockoff.getInstance().mapdata.getCurrentMiddleYLength(),
                    knockoff.getInstance().mapdata.getCurrentMiddleZLength(), LookAnchor.EYES
            );
        }
    }
    //checks for space for the spawn platform
    //I decided to make it so that it should not touch the ground, and should have clear blocks above it.
    private static boolean hasClearSpawnPlatformSpace(Location middleLoc) {
        //world null check
        World world = middleLoc.getWorld();
        if (world == null) {
            return false;
        }
        //the location of the middle block
        int centerX = middleLoc.getBlockX();
        int centerY = middleLoc.getBlockY();
        int centerZ = middleLoc.getBlockZ();

        //basicly scans a 9 by 9 area area around the platform which needs to be clear.
        //The platform is 3 by 3, and also it should not have any blocks within the 3 blocks of itself in horizontal direction
        //As well as checks below and above to make sure that the player would not be in the terrain and that the player has enough space above.
        //so it is not simple to get on to the platform for enemies.
        for (int x = -4; x <= 4; x++) {
            for (int z = -4; z <= 4; z++) {
                //must have 3 blocks below air and 4 blocks above
                for (int y = -3; y <= 4; y++) {
                    //if there are any blocks which are not passible in this area makes so it will not spawn there.
                    if (!world.getBlockAt(centerX + x, centerY + y, centerZ + z).isPassable()) {
                        return false;
                    }
                }
            }
        }
        //If it reached to this point means the platform is cleared and can be spawned.
        return true;
    }


    private static boolean hasNearbyTerrain(Location loc) {
        World world = loc.getWorld();
        for (int dist = 1; dist <= 10; dist++) {
            if (!world.getBlockAt(loc.clone().add(dist, 0, 0)).getType().equals(Material.AIR)) return true;
            if (!world.getBlockAt(loc.clone().add(-dist, 0, 0)).getType().equals(Material.AIR)) return true;
            if (!world.getBlockAt(loc.clone().add(0, dist, 0)).getType().equals(Material.AIR)) return true;
            if (!world.getBlockAt(loc.clone().add(0, -dist, 0)).getType().equals(Material.AIR)) return true;
            if (!world.getBlockAt(loc.clone().add(0, 0, dist)).getType().equals(Material.AIR)) return true;
            if (!world.getBlockAt(loc.clone().add(0, 0, -dist)).getType().equals(Material.AIR)) return true;
        }
        return false;
    }

    private static void applyTeamStyle(Block b, String team) {
        switch (team) {
            case "blue", "cyan", "green", "lemon" -> b.setType(Material.WHITE_GLAZED_TERRACOTTA);
            case "lime", "magenta", "orange", "peach" -> b.setType(Material.LIGHT_GRAY_GLAZED_TERRACOTTA);
            case "purple", "white", "yellow", "red" -> b.setType(Material.GRAY_GLAZED_TERRACOTTA);
            case "weak", "strong" -> b.setType(Material.BLACK_GLAZED_TERRACOTTA);
        }
        Directional dir = (Directional) b.getBlockData();
        switch (team) {
            case "blue", "lime", "purple", "weak" -> dir.setFacing(BlockFace.EAST);
            case "cyan", "magenta", "red", "strong" -> dir.setFacing(BlockFace.NORTH);
            case "green", "orange", "white" -> dir.setFacing(BlockFace.SOUTH);
            case "lemon", "peach", "yellow" -> dir.setFacing(BlockFace.WEST);
        }
        b.setBlockData(dir);
        b.getState().update();
    }

    public static void CloneNewMapSection() {
        MapManager.CloneNewMapSection();

        MapData md = knockoff.getInstance().mapdata;
        //cool (but gimmicky) things we do *after* the new section generates


        /*if (md.extras.PassiveCopperGolems) {
            int limit = knockoff.getInstance().getRandomNumber(2, 5);
            for (int i = 0; i < limit; i++) {
                Location loc = hazard.getValidSpot(true); //weird method but I dont wanna copy paste code
                loc.getWorld().spawn(loc, CopperGolem.class, entity -> {
                    entity.setOxidizing(CopperGolem.Oxidizing.waxed());
                    switch (knockoff.getInstance().getRandomNumber(1, 6)) {
                        case 1, 3, 5 -> {entity.setWeatheringState(WeatheringCopperState.UNAFFECTED);}
                        case 2, 4, 6 -> {entity.setWeatheringState(WeatheringCopperState.OXIDIZED);}
                    }
                    entity.getAttribute(Attribute.MAX_HEALTH).setBaseValue(3);
                });
            }
            //TODO put shit in (copper) chests around the map if any exist
        }
         */
    }

    private static void switchMapPhase() {
        boolean wasOvertime = mapSpeedPhase.isOvertime;

        //probably a better way of doing this with enums
        switch (mapSpeedPhase) {
            case one -> {mapSpeedPhase = MapSpeedPhases.two;}
            case two -> {mapSpeedPhase = MapSpeedPhases.three;}
            case three -> {mapSpeedPhase = MapSpeedPhases.overtime_1;}

            case overtime_1 -> {mapSpeedPhase = MapSpeedPhases.overtime_2;}
            case overtime_2 -> {mapSpeedPhase = MapSpeedPhases.overtime_3;}
            case overtime_3 -> {mapSpeedPhase = MapSpeedPhases.overtime_4;}
            case overtime_4 -> {mapSpeedPhase = MapSpeedPhases.overtime_5;}
            case overtime_5, overtime_6 -> {mapSpeedPhase = MapSpeedPhases.overtime_6;}
        }
        switchMapPhaseIn = mapSpeedPhase.switchToNextPhaseIn;

        if (mapSpeedPhase.isOvertime != wasOvertime) {
            Bukkit.getServer().sendMessage(translatable("crystalized.game.knockoff.chat.overtime").color(GOLD));
        } else {
            Bukkit.getServer().sendMessage(translatable("crystalized.game.knockoff.chat.overtime.explanation").color(GOLD));
        }
    }


    //Picks a random powerup, making the Boost and Grappling orbs more likely as the
    //game progresses. Boosted weight grows from 1x up to
    //a cap, so early game stays balanced while late game skews toward these orbs.
    private static String pickWeightedPowerup() {
        double bonus = Math.min(5.0, 1.0 + Round / 4.0);
        double total = 0;
        List<Double> weights = new ArrayList<>();
        for (Object o : KnockoffItem.ItemList) {
            String item = o.toString();
            double w = (item.equals("BoostOrb") || item.equals("GrapplingOrb")) ? bonus : 1.0;
            weights.add(w);
            total += w;
        }
        double r = Math.random() * total;
        double acc = 0;
        for (int i = 0; i < KnockoffItem.ItemList.size(); i++) {
            acc += weights.get(i);
            if (r < acc) {
                return KnockoffItem.ItemList.get(i).toString();
            }
        }
        return KnockoffItem.ItemList.get(KnockoffItem.ItemList.size() - 1).toString();
    }

    public static void SpawnRandomPowerup(String pu) {
        String powerup;
        if (pu == null) {
            powerup = pickWeightedPowerup();
        } else {
            powerup = pu;
        }
        boolean IsValidSpot = false;
        Location blockloc = new Location(knockoff.getInstance().getGameWorld(), 0, 0, 0);
        Location blockloc2 = new Location(knockoff.getInstance().getGameWorld(), 0, 0, 0);
        int attempts = 0;
        while (!IsValidSpot && knockoff.getInstance().gameManager != null && attempts < 1000) { //attempt cap prevents an infinite loop freezing the server
            attempts++;
            blockloc = new Location(knockoff.getInstance().getGameWorld(),
                    knockoff.getInstance().getRandomNumber(GameManager.SectionPlaceLocationX, knockoff.getInstance().mapdata.getCurrentXLength()) + 0.5,
                    knockoff.getInstance().getRandomNumber(GameManager.SectionPlaceLocationY, knockoff.getInstance().mapdata.getCurrentYLength()),
                    knockoff.getInstance().getRandomNumber(GameManager.SectionPlaceLocationZ, knockoff.getInstance().mapdata.getCurrentZLength()) + 0.5
            );
            blockloc2 = new Location(knockoff.getInstance().getGameWorld(),
                    blockloc.getX(),
                    blockloc.getY() + 1,
                    blockloc.getZ()
            );
            if ((!blockloc.getBlock().getType().equals(Material.AIR)) && blockloc2.getBlock().getType().equals(Material.AIR)) {
                IsValidSpot = true;
            } else {
                IsValidSpot = false;
            }
        }
        if (!IsValidSpot) {
            knockoff.getInstance().getLogger().severe("Could not find a valid spot to spawn a powerup after 1000 attempts. Skipping.");
            return; //couldn't find a valid spot, skip the powerup instead of freezing the server
        }
        KnockoffItem.DropPowerup(new Location(knockoff.getInstance().getGameWorld(), blockloc.getBlockX(), blockloc.getBlockY() + 1, blockloc.getBlockZ()), powerup);
    }

    public static void convertBlocktoCrystal(Block b) {
        if (!(b.getType().equals(Material.MANGROVE_LEAVES) || b.isEmpty() || b.getType().equals(Material.LIGHT) || b.getType().equals(Material.STRING))) {
            String blockString = b.getType().toString().toLowerCase();
            if (Tag.SLABS.isTagged(b.getType())) {
                BlockData bd = b.getBlockData();
                BlockData bd2 = Material.CUT_COPPER_SLAB.createBlockData();
                bd.copyTo(bd2);
                b.setBlockData(bd2);
            } else if (Tag.STAIRS.isTagged(b.getType())) {
                BlockData bd = b.getBlockData();
                BlockData bd2 = Material.CUT_COPPER_STAIRS.createBlockData();
                bd.copyTo(bd2);
                b.setBlockData(bd2);
            } else if (Tag.WOODEN_SHELVES.isTagged(b.getType())) {
                BlockFace lastFacing = ((Shelf) b.getBlockData()).getFacing();
                b.setType(Material.OAK_SHELF);
                Shelf bd = (Shelf) b.getBlockData();
                bd.setPowered(false);
                bd.setFacing(lastFacing);
                bd.setSideChain(SideChaining.ChainPart.LEFT);
                b.setBlockData(bd);
                b.getState().update(false);
            } else if (blockString.contains("glass")) {
                if (blockString.contains("pane")) {
                    BlockData bd = b.getBlockData();
                    BlockData bd2 = Material.PINK_STAINED_GLASS_PANE.createBlockData();
                    bd.copyTo(bd2);
                    b.setBlockData(bd2);
                } else {
                    b.setType(Material.PINK_STAINED_GLASS);
                }
            } else if (Tag.WOOL_CARPETS.isTagged(b.getType()) || Tag.RAILS.isTagged(b.getType()) || Tag.PRESSURE_PLATES.isTagged(b.getType())) {
                b.setType(Material.PINK_CARPET);
            } else if (Tag.FENCES.isTagged(b.getType()) || Tag.WALLS.isTagged(b.getType()) || Tag.BARS.isTagged(b.getType())) {
                b.setType(Material.PINK_STAINED_GLASS_PANE);
            } else if (b.getType().equals(Material.SCULK_SENSOR) || b.getType().equals(Material.CALIBRATED_SCULK_SENSOR)) {
                b.setType(Material.CUT_COPPER_SLAB);
            } else if (Tag.WOODEN_BUTTONS.isTagged(b.getType())) {
                b.setType(Material.CHERRY_BUTTON);
            }

            else {
                b.setType(Material.AMETHYST_BLOCK);
            }
        }
    }

    public static void startBreakingCrystal(Block b, int addedDelay, int addedPeriod, boolean convert) {
        if (b.getType().equals(Material.AIR)) {return;} //dont crystallize nothing lol
        //gets the task and removes it from the list if it is there.
        BukkitTask oldTask = breakingAndCrystalizingCrystalsTasks.remove(b);
        //if it is not null makes sure that the task in canceled
        if (oldTask != null) {
            oldTask.cancel();
        }
        //makes sure that blocks is cleared before adding it
        blocksCrystallizing.remove(b);
        blocksCrystallizing.add(b);
        BukkitTask newTask  = new BukkitRunnable() {
            float breaking = 0.0F;
            int entityID = knockoff.getInstance().getRandomNumber(1, 10000);
            public void run() {
                if (knockoff.getInstance().gameManager == null) {
                    blocksCrystallizing.remove(b);
                    breakingAndCrystalizingCrystalsTasks.remove(b);
                    cancel();
                    return;
                }
                if (convert) {
                    convertBlocktoCrystal(b);
                }
                FloodgateApi fApi = FloodgateApi.getInstance();
                if (breaking == 1F || breaking > 1F) {
                    for (Player p : Bukkit.getOnlinePlayers()) {
                        if (!fApi.isFloodgatePlayer(p.getUniqueId()) && !(blocksCrystallizing.size() > 250)) { //To prevent lagging on low end bedrock devices
                            p.sendBlockDamage(b.getLocation(), 0, entityID);
                        }
                        if (!b.isEmpty() && b.getLocation().getNearbyEntities(10, 10, 10).contains(p)) {
                            p.playSound(b.getLocation(), "minecraft:block.amethyst_block.break", 1, 1);
                        }
                    }
                    //removes the player placed blocks from the set and cleares the task
                    playerPlacdBlocks.remove(b);
                    spawnPlatformBlocks.remove(b);
                    b.setType(Material.AIR);
                    blocksCrystallizing.remove(b);
                    breakingAndCrystalizingCrystalsTasks.remove(b);
                    cancel();
                    return;
                }
                if (b.getType().equals(Material.AIR)) { //For if the blocks get broken during this
                    playerPlacdBlocks.remove(b);
                    spawnPlatformBlocks.remove(b);
                    blocksCrystallizing.remove(b);
                    breakingAndCrystalizingCrystalsTasks.remove(b);
                    cancel();
                    return;
                }
                for (Player p : Bukkit.getOnlinePlayers()) {
                    if (!fApi.isFloodgatePlayer(p.getUniqueId()) && !(blocksCrystallizing.size() > 400)) { //To prevent lagging on low end (bedrock) devices
                        p.sendBlockDamage(b.getLocation(), breaking, entityID);
                    }
                }
                breaking = breaking + 0.2F;
            }
        }.runTaskTimer(knockoff.getInstance(), addedDelay, addedPeriod);
        //stores the new task so it can be replaced with another hazard which relies on block decaying like map split and crystalizing floor
        breakingAndCrystalizingCrystalsTasks.put(b, newTask);
    }

    private static String getMapArrowToMid(Player p) {
        Location p_loc = p.getLocation().clone();
        p_loc.setY(0);
        p_loc.setPitch(0);

        MapData md = knockoff.getInstance().mapdata;
        Location loc = new Location(knockoff.getInstance().getGameWorld(), md.getCurrentMiddleXLength(), md.getCurrentMiddleYLength(), md.getCurrentMiddleZLength());
        loc.setY(0);

        Vector blockDirection = loc.subtract(p_loc).toVector().normalize();

        double x1 = blockDirection.getX();
        double z1 = blockDirection.getZ();
        double x2 = p_loc.getDirection().getX();
        double z2 = p_loc.getDirection().getZ();

        double angle = Math.toDegrees(Math.atan2(x1 * z2 - z1 * x2, x1 * x2 + z1 * z2));

        if (angle >= -22.5 && angle <= 22.5) {
            return "\uE110";
        } else if (angle <= 67.5 && angle > 0) {
            return "\uE117";
        } else if (angle <= 112.5 && angle > 0) {
            return "\uE116";
        } else if (angle <= 157.5 && angle > 0) {
            return "\uE115";
        } else if (angle >= -67.5 && angle < 0) {
            return "\uE111";
        } else if (angle >= -112.5 && angle < 0) {
            return "\uE112";
        } else if (angle >= -157.5 && angle < 0) {
            return "\uE113";
        } else if (angle <= 190 && angle >= -190) {
            return "\uE114";
        } else {
            return "?";
        }
    }

    public static List<Block> showdownBlockList = new ArrayList<>();

    public static void startShowdown() {
        for (Player p : Bukkit.getOnlinePlayers()) {
            PlayerData pd = knockoff.getInstance().gameManager.getPlayerData(p);
            if (pd == null) continue;
            if (pd.lives > 1) {
                pd.lives = 1;
                p.sendMessage(translatable("crystalized.game.knockoff.chat.one_life").color(RED)); //TODO translatable
                p.playSound(p, "minecraft:block.note_block.pling", 1, 0.5f);
            }
        }
        showdownModeStarted = true;
        for (Player p : Bukkit.getOnlinePlayers()) {
            p.showTitle(Title.title(
                    translatable("crystalized.game.knockoff.chat.showdown").color(WHITE).decoration(TextDecoration.BOLD, true), //TODO make this translatable
                    translatable("crystalized.game.knockoff.chat.showdown.has_begun").color(WHITE).decoration(TextDecoration.BOLD, true),
                    Title.Times.times(Duration.ofSeconds(1), Duration.ofSeconds(4), Duration.ofSeconds(1)))
            );
            p.playSound(p, "minecraft:entity.lightning_bolt.thunder", 1, 1);
        }
        showdownCrystallizeMap();
    }

    private static void showdownCrystallizeMap() {
        com.sk89q.worldedit.world.World world = BukkitAdapter.adapt(knockoff.getInstance().getGameWorld());
        try (EditSession editSession = Fawe.instance().getWorldEdit().newEditSession(world)) {
            MapData md = knockoff.getInstance().mapdata;
            Region region = new CuboidRegion(
                    BlockVector3.at(
                            GameManager.SectionPlaceLocationX,
                            GameManager.SectionPlaceLocationY,
                            GameManager.SectionPlaceLocationZ
                    ),
                    BlockVector3.at(
                            GameManager.SectionPlaceLocationX + md.CurrentXLength,
                            GameManager.SectionPlaceLocationY + md.CurrentYLength,
                            GameManager.SectionPlaceLocationZ + md.CurrentZLength
                    )
            );
            for (BlockVector3 bV3 : region) {
                Block b = new Location(knockoff.getInstance().getGameWorld(), bV3.x(), bV3.y(), bV3.z()).getBlock();
                if (!b.isEmpty()) {
                    showdownBlockList.add(b);
                }
            }
        } catch (Exception e) {
            Bukkit.getLogger().log(Level.SEVERE, "[GAMEMANAGER] Exception occured within the worldedit API:");
            e.printStackTrace();
        }

        for (Block b : showdownBlockList) {
            GameManager.startBreakingCrystal(b, knockoff.getInstance().getRandomNumber(4 * 20, 25 * 20), knockoff.getInstance().getRandomNumber(20, 8 * 20), true);
        }
    }

    public static void decideMapDirection() {
        switch (knockoff.getInstance().getRandomNumber(1, 10)) {
            case 1, 4, 7 -> {
                GameManager.plannedDirection = mapDirections.EAST;
            }
            case 2, 5, 8 -> {
                GameManager.plannedDirection = mapDirections.SOUTH;
            }
            case 3, 6, 9 -> {
                GameManager.plannedDirection = mapDirections.WEST;
            }
        }
    }
}

class TabMenu {
    static Component StatsPlayerList = text("");

    public static void SendTabMenu(Player p) {
        StatsPlayerList = text("");

        //Header
        p.sendPlayerListHeader(
                text("\n")
                        .append(text("Crystalized: ").color(LIGHT_PURPLE).append(text("Knockoff").color(GOLD)))
                        .append(text("\n"))
        );


        for (TeamData td : Teams.team_datas) {
            if (td.name.equals("spectator")) continue;
            List<String> team = Teams.get_team_from_string(td.name);
            for (String string : team) {
                Player player = Bukkit.getPlayer(string);
                if (player == null) continue;
                PlayerData pd = knockoff.getInstance().gameManager.getPlayerData(player);
                if (pd == null) continue;
                StatsPlayerList = StatsPlayerList.append();
                    if (pd.isOnline) {
                        if (pd.isPlayerDead) {
                            if (pd.isEliminated) {
                                StatsPlayerList = text("")
                                        .append(StatsPlayerList)
                                        .append(text("\n \uE139 ")
                                        );
                            } else {
                                StatsPlayerList = text("")
                                        .append(StatsPlayerList)
                                        .append(text("\n " + getDeathTimerIcon(player) + " ")
                                        );
                            }
                        } else {
                            StatsPlayerList = text("")
                                    .append(StatsPlayerList)
                                    .append(text("\n \uE138 ")
                                    );
                        }
                    } else {
                        StatsPlayerList = text("")
                                .append(StatsPlayerList)
                                .append(text("\n [Disconnected] ")
                                );
                    }
                    if (!pd.cachedRankIcon_full.equals(text(""))) {
                        StatsPlayerList = StatsPlayerList
                                .append(pd.cachedRankIcon_full).append(text(" "));
                    }
                    if (pd.isEliminated) {
                        StatsPlayerList = StatsPlayerList
                                .append(player.displayName().color(DARK_GRAY).decoration(TextDecoration.STRIKETHROUGH, true));
                    } else {
                        StatsPlayerList = StatsPlayerList
                                .append(player.displayName());
                    }
                    StatsPlayerList = StatsPlayerList
                            .append(text(" \uE101 "))
                            .append(text(pd.getKills()))
                            .append(text(" \uE103 "))
                            .append(text(pd.getDeaths()));
            }
        }

        p.sendPlayerListFooter(text("")
                .append(text("---------------------------------------------------").color(GRAY))
                .append(StatsPlayerList).color(WHITE)
                .append(text("\n---------------------------------------------------\n\n").color(GRAY))
                .append(text("Knockoff Version: " + knockoff.getInstance().getDescription().getVersion()).color(DARK_GRAY))
        );
    }

    private static String getDeathTimerIcon(Player p) {
        PlayerData pd = knockoff.getInstance().gameManager.getPlayerData(p);
        if (pd == null) return "\uE130";
        //TODO figure out this shit I hate maths

        return "\uE130";

        //return "unknown";
    }
}

class KnockoffProtocolLib implements PacketListener {
    @Override
    public void onPacketSend(PacketSendEvent event){
        if(event.getPacketType() != PacketType.Play.Server.ENTITY_METADATA) {
        return;
        }
        event.markForReEncode(true);
        WrapperPlayServerEntityMetadata metaWrapper = new WrapperPlayServerEntityMetadata(event);
        GameManager gc = knockoff.getInstance().gameManager;
        Player updated_player = get_player_by_entity_id(metaWrapper.getEntityId());
        if (gc == null
              || updated_player == null
                || !Teams.GetPlayerTeam(updated_player).equals(Teams.GetPlayerTeam(Bukkit.getPlayer(event.getUser().getUUID())))){
           return;
        }
        List<EntityData<?>> data = metaWrapper.getEntityMetadata();
        data.add(new EntityData<>(0, EntityDataTypes.BYTE, ((Integer) 0x40).byteValue()));
        metaWrapper.setEntityMetadata(data);
    }

    /*

    public static PacketAdapter make_allys_glow() {
        return new PacketAdapter(knockoff.getInstance(), PacketType.Play.Server.ENTITY_METADATA) {
            @Override
            public void onPacketSending(PacketEvent event) {
                GameManager gc = knockoff.getInstance().gameManager;
                PacketContainer packet = event.getPacket();
                Player updated_player = get_player_by_entity_id(packet.getIntegers().read(0));
                if (gc == null
                        || updated_player == null
                        || !Teams.GetPlayerTeam(updated_player).equals(Teams.GetPlayerTeam(event.getPlayer()))) {
                    return;
                }
                event.setPacket(packet = packet.deepClone());
                List<WrappedDataValue> wrappedData = packet.getDataValueCollectionModifier().read(0);
                for (WrappedDataValue wdv : wrappedData) {
                    if (wdv.getIndex() == 0) {
                        byte b = (byte) wdv.getValue();
                        b |= 0b01000000;
                        wdv.setValue(b);
                    }
                }
            }
        };


    }

     */

    private static Player get_player_by_entity_id(int id) {
        for (Player player : Bukkit.getOnlinePlayers()) {
            if (player.getEntityId() == id) {
                return player;
            }
        }
        return null;
    }
}

class HazardsManager {

    public static final List<hazard> hazards = new ArrayList<>();

    public HazardsManager() {
        MapData md = knockoff.getInstance().mapdata;

        hazards.clear();
        hazards.add(new TNT("tnt"));
        hazards.add(new SlimeTime("slimetime"));
        hazards.add(new FlyingCars("flyingcars"));
        hazards.add(new PoisonBushes("poisonbushes"));
        hazards.add(new FloorIsCrystals("flooriscrystals"));
        hazards.add(new SplitMapInHalf("splitmapinhalf"));
        hazards.add(new Train("train"));
        hazards.add(new WaterSprouts("watersprouts"));

        hazards.add(new PufferfishOfDoom("pufferfish"));
        hazards.add(new BeeAttack("beeattack"));
        hazards.add(new SlimesOfStacking("slimesofstacking"));
        hazards.add(new Lightning("lightning"));

        for (int i = 0; i < 3; i++) {
            //tried with md.map_nameString, it also works
            //Made it work with md.extras.exclusiveHazard, just needs to be in a config.
            switch (md.extras.exclusiveHazard) {
                case "TrialChamber" -> {hazards.add(new Exclusive_TrialChamber("TrialChamber"));}
                case "Elements" -> {hazards.add(new Exclusive_Elementals("Elementals"));}
            }
        }

        Collections.shuffle(hazards);

        new BukkitRunnable() {
            int timer = knockoff.getInstance().getRandomNumber(30, 60);
            public void run() {
                if (knockoff.getInstance().gameManager == null || knockoff.getInstance().gameManager.state == GameState.END) {
                    cancel();
                    return;
                }
                if (timer == 0 && !knockoff.getInstance().gameManager.showdownModeStarted) {
                    timer = knockoff.getInstance().getRandomNumber(30, 60);
                    NewHazard(hazards.get(knockoff.getInstance().getRandomNumber(0, hazards.size())));
                }

                timer--;
            }
        }.runTaskTimer(knockoff.getInstance(), 0 ,20);
    }

    public void NewHazard(hazard type) {
        //Addded a null checker, when type is equal to null.
        //This is safest for example when map config is not set up to have extras.
        if(type == null){
            knockoff.getInstance().getLogger().warning("Trying to spawn a hazard that doesn't exist. Make sure that you added extras to map config if" +
                    " the map is supposed to have extra map based hazards.");
            //returns so the further code doesn't excecute
            return;
        }
        try {
            type.start();
        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    public hazard getHazard(String name) {
        //Shows the hazard that is being searched
        knockoff.getInstance().getLogger().info("Looking for hazard: " + name + "");
        for (hazard h : hazards) {
            //Shows all registered hazards, was used for debuging
            knockoff.getInstance().getLogger().info("Hazards that exists: " + h.name + "");
            //Made so it ignores case.
            if (h.name.equalsIgnoreCase(name)) {
                return h;
            }
        }
        return null;
    }
}
