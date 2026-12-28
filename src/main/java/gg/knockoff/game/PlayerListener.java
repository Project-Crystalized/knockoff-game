package gg.knockoff.game;

import com.destroystokyo.paper.event.player.PlayerConnectionCloseEvent;
import gg.crystalized.lobby.*;
import io.papermc.paper.block.TileStateInventoryHolder;
import io.papermc.paper.event.block.VaultChangeStateEvent;
import io.papermc.paper.event.player.AsyncChatEvent;
import io.papermc.paper.event.player.PrePlayerAttackEntityEvent;
import net.kyori.adventure.key.Key;
import net.kyori.adventure.sound.Sound;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.title.Title;
import net.kyori.adventure.util.TriState;
import org.bukkit.*;
import org.bukkit.attribute.Attribute;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.data.type.Vault;
import org.bukkit.entity.*;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockFromToEvent;
import org.bukkit.event.block.FluidLevelChangeEvent;
import org.bukkit.event.entity.*;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.player.*;
import net.kyori.adventure.text.Component;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.util.Vector;
import org.geysermc.floodgate.api.FloodgateApi;

import java.time.Duration;
import java.util.*;
import java.util.logging.Level;

import static net.kyori.adventure.text.Component.text;
import static net.kyori.adventure.text.Component.translatable;

public class PlayerListener implements Listener {

	@EventHandler
	public void PlayerDisconnectMessage(PlayerQuitEvent event) {
		event.quitMessage(Component.text(""));
		event.getPlayer().getPersistentDataContainer().remove(Teams.TEAM_KEY);
	}

	@EventHandler
	public void onPlayerJoin(PlayerJoinEvent event) {
		Player p = event.getPlayer();
		FloodgateApi floodgateapi = FloodgateApi.getInstance();
		event.joinMessage(Component.text(""));
		//makes sure all active effects are cleared, cause I noticed strenght 2 was staying
		p.clearActivePotionEffects();
		GameManager.unsetSpectator(p);
		if (knockoff.getInstance().gameManager == null) {
			//No game is running, so make sure no stale team is left on the player
			p.getPersistentDataContainer().remove(Teams.TEAM_KEY);
			//teleports at the spawn area in the waiting/source world
			p.teleport(knockoff.getInstance().mapdata.get_que_spawn(knockoff.getInstance().getSourceWorld()));
			p.getInventory().clear();
			p.getAttribute(Attribute.MAX_HEALTH).setBaseValue(20);
			p.setHealth(20);
			p.setFoodLevel(20);
			p.setScoreboard(Bukkit.getScoreboardManager().getMainScoreboard());
			p.setGameMode(GameMode.ADVENTURE);
			p.setExp(0);
			p.setLevel(0);
			p.removePotionEffect(PotionEffectType.REGENERATION);
			p.removePotionEffect(PotionEffectType.HUNGER);
			p.removePotionEffect(PotionEffectType.RESISTANCE);
			p.removePotionEffect(PotionEffectType.JUMP_BOOST); // Should remove slime time if you somehow still have it
			p.removePotionEffect(PotionEffectType.POISON); // Removes Poisonous Bushes' effect
			p.removePotionEffect(PotionEffectType.SLOWNESS);
			p.addPotionEffect(new PotionEffect(PotionEffectType.HUNGER, PotionEffect.INFINITE_DURATION, 1, false, false, true));
			p.addPotionEffect(new PotionEffect(PotionEffectType.RESISTANCE, PotionEffect.INFINITE_DURATION, 255, false, false, false));
			p.sendPlayerListHeaderAndFooter(
					// Header
					text("\n")
							.append(text("Crystalized: ").color(NamedTextColor.LIGHT_PURPLE)
									.append(text("Knockoff").color(NamedTextColor.GOLD)))
							.append(text("\n")),

					// Footer
					translatable("crystalized.game.knockoff.chat.report_bugs")
							.append(text("\n https://github.com/Project-Crystalized ").color(NamedTextColor.GRAY)));
			new QueueScoreBoard(p);

			ItemStack leavebutton = new ItemStack(Material.COAL, 1);
			ItemMeta leavebuttonim = leavebutton.getItemMeta();
			leavebuttonim.setItemModel(new NamespacedKey("crystalized", "ui/leave"));
			leavebuttonim.displayName(Component.translatable("crystalized.game.generic.to_lobby").color(NamedTextColor.RED).decoration(TextDecoration.ITALIC, false));
			leavebutton.setItemMeta(leavebuttonim);
			p.getInventory().setItem(App.BackToHub.slot, leavebutton);

			if (floodgateapi.isFloodgatePlayer(p.getUniqueId())) {
				p.sendMessage(text("-".repeat(40)));
			} else {
				p.sendMessage(text(" ".repeat(55)).decoration(TextDecoration.STRIKETHROUGH,  true));
			}
			p.sendMessage(
					text("\n")
							.append(translatable("crystalized.game.knockoff.name").color(NamedTextColor.GOLD).append(text(" \uE12E").color(NamedTextColor.WHITE)))
							.append(text("\n").append(translatable("crystalized.game.knockoff.chat.tutorial").color(NamedTextColor.GRAY)))
							.append(text("\n"))
			);
			if (floodgateapi.isFloodgatePlayer(p.getUniqueId())) {
				p.sendMessage(text("-".repeat(40)));
			} else {
				p.sendMessage(text(" ".repeat(55)).decoration(TextDecoration.STRIKETHROUGH,  true));
			}
		} else {
			knockoff.getInstance().gameManager.addSpectator(p);
			p.sendMessage(translatable("crystalized.game.knockoff.chat.spec_join").color(NamedTextColor.GRAY));
			//Hides tab like in Crystal Blitz
			for (Player player1 : Bukkit.getOnlinePlayers()) {
				for (Player player2 : Bukkit.getOnlinePlayers()) {
					player1.unlistPlayer(player2);
				}
			}
			CustomPlayerNametags.CustomPlayerNametags(p);
		}
		//must happen regardless as all players should be consindered, otherwise if spectator becomes a player again they won't jump
		//tested with kicking off. 
		new BukkitRunnable() {
			int padCooldown = 0; //in ticks
			public void run() {
				if (!p.isOnline()) {
					cancel();
					return;
				}

				//launch/effect pads
				if (padCooldown == 0) {
					//Prevents adventure spectators launch while game is going on
					if (knockoff.getInstance().gameManager == null || p.getGameMode() == GameMode.SURVIVAL) {
						Block block_under = p.getLocation().getBlock().getRelative(BlockFace.DOWN);
						switch (block_under.getType()) {
							case Material.COPPER_BLOCK -> {
								p.playSound(p, "crystalized:effect.hazard_positive", 1, 1);
								p.setVelocity(p.getLocation().getDirection().multiply(1.5));
								padCooldown = 20;
							}
							case Material.CHISELED_COPPER -> {
								p.playSound(p, "crystalized:effect.hazard_positive", 1, 1);
								p.addPotionEffect(new PotionEffect(PotionEffectType.JUMP_BOOST, (20), 7));
								padCooldown = 20;
							}
							case Material.CUT_COPPER -> {
								p.playSound(p, "crystalized:effect.hazard_positive", 1, 1);
								p.addPotionEffect(new PotionEffect(PotionEffectType.LEVITATION, 40, 6));
								padCooldown = 35;
							}
						}
					}
				} else {
					padCooldown--;
				}
			}
		}.runTaskTimer(knockoff.getInstance(), 1, 1);
	}

	@EventHandler
	public void onHunger(FoodLevelChangeEvent event) {
		event.setCancelled(true);
	}

	@EventHandler
	public void onPlayerDeath(PlayerDeathEvent event) {
		//When dying cleares the effects and reapllies the effects which are supposed to be there
		//So that the player won't keep those effects
		event.getPlayer().clearActivePotionEffects();
		event.getPlayer().addPotionEffect(new PotionEffect(PotionEffectType.HUNGER, PotionEffect.INFINITE_DURATION, 1, false, false, true));
		event.getPlayer().addPotionEffect(new PotionEffect(PotionEffectType.RESISTANCE, PotionEffect.INFINITE_DURATION, 255, false, false, false));
		event.setCancelled(true);

		Player player = event.getPlayer();
		if (knockoff.getInstance().gameManager == null) return;

		PlayerData pd = knockoff.getInstance().gameManager.getPlayerData(player);
		if (pd == null) return;
		if (!player.getGameMode().equals(GameMode.SURVIVAL)) {
			return;
		}
		for (Player p : Bukkit.getOnlinePlayers()) {
			if (Teams.GetPlayerTeam(p).equals(Teams.GetPlayerTeam(player)) && !player.equals(p)) {
				p.playSound(p, "crystalized:effect.ally_kill", 50, 1);
			}
		}
		player.setGameMode(GameMode.SPECTATOR);
		if (player.getKiller() == null) {
			Bukkit.getServer().sendMessage(text("[\uE103] ")
					.append(pd.cachedRankIcon_small)
					.append(text(" "))
					.append(player.displayName())
					.append(translatable("crystalized.game.knockoff.chat.deathgeneric")));
		} else {
			Bukkit.getServer().sendMessage(text("[\uE103] ")
					.append(pd.cachedRankIcon_small)
					.append(text(" "))
					.append(player.displayName())
					.append(translatable("crystalized.game.knockoff.chat.deathknockoff"))
					.append(player.getKiller().displayName()));
			Player attacker = player.getKiller();
			PlayerData pda = knockoff.getInstance().gameManager.getPlayerData(attacker);
			if (pda == null) return;
			pda.addKill(1);
			pda.killsThisLife++;
			try {
				if (pda.killsThisLife >= 5 && "TrialChamber".equals(knockoff.getInstance().mapdata.extras.exclusiveHazard)) {
					Achievement metaldeer = Achievement.getAchievement("ko_metaldeer", attacker);
					if (metaldeer != null) {
						metaldeer.setProgress(100);
					}
				}
			} catch (NoClassDefFoundError e) {}
			attacker.showTitle(Title.title(text(" "), text("[\uE103] ").append(player.displayName()),
					Title.Times.times(Duration.ofMillis(250), Duration.ofSeconds(1), Duration.ofMillis(250))));
			attacker.playSound(attacker, "crystalized:effect.enemy_kill", 50, 1);
			for (Player p : Bukkit.getOnlinePlayers()) {
				//p.playSound(p, "minecraft:block.anvil.place", 0.5F, 0.5f); //commented out since this is kinda annoying
				p.playSound(player.getLocation(), "minecraft:entity.firework_rocket.blast_far", 4, 1); //TODO make actual firework
			}

			//achievements shit
			try {
				if (attacker.getInventory().getItemInMainHand().getType().equals(Material.GOLDEN_SWORD)) { //too lazy to properly check for a glove, this should work fine
					Achievement.getAchievement("ko_glovekill", attacker).setProgress(100);
				}
			} catch (NoClassDefFoundError e) {}
		}
		pd.addDeath(1);
		pd.killsThisLife = 0;
		pd.isPlayerDead = true;

		// Next best thing to delaying a task ig
		new BukkitRunnable() {
			@Override
			public void run() {
				//made sure it works with the game world
				Location loc = new Location(knockoff.getInstance().getGameWorld(), knockoff.getInstance().mapdata.getCurrentMiddleXLength(),
						knockoff.getInstance().mapdata.getCurrentMiddleYLength() + 10,
						knockoff.getInstance().mapdata.getCurrentMiddleZLength());
				player.teleportAsync(loc);
				cancel();
			}
		}.runTaskTimer(knockoff.getInstance(), 2, 20);

		pd.takeawayLife(1);
		if (pd.getLives() > 0) {
			player.getAttribute(Attribute.MAX_HEALTH).setBaseValue(pd.getLives() * 2);

			switch (pd.getLives()) {
				case 4 -> {pd.setDeathtimer(4);} //4
				case 3 -> {pd.setDeathtimer(8);} //8
				case 2 -> {pd.setDeathtimer(10);} //10
				case 1 -> {pd.setDeathtimer(12);} //12
				default -> {pd.setDeathtimer(4);} //4
			}

			new BukkitRunnable() {
				public void run() {
					if (knockoff.getInstance().gameManager == null) {
						cancel();
						return;
					}
					player.sendActionBar(translatable("crystalized.game.knockoff.respawn1")
							.append(Component.text(pd.getDeathtimer()))
							.append(translatable("crystalized.game.knockoff.respawn2")));
					switch (pd.getDeathtimer()) {
						case 3 -> {
							player.playSound(player, "crystalized:effect.knockoff_countdown", 50, 1);
						}
						case 2 -> {
							player.playSound(player, "crystalized:effect.knockoff_countdown", 50, 1.25F);
						}
						case 1 -> {
							player.playSound(player, "crystalized:effect.knockoff_countdown", 50, 1.5F);
						}
						case 0 -> {
							player.playSound(player, "crystalized:effect.knockoff_countdown", 50, 2);
						if (GameManager.state == GameState.GAME && player.isOnline()) {
							knockoff.getInstance().gameManager.spawnSpawnPlatformAndTP(List.of(player.getName()), 4 * 20, false);
								player.setGameMode(GameMode.SURVIVAL);
								GameManager.giveMissingTeamBlocks(player);
								pd.setDeathtimer(0);
								pd.isPlayerDead = false;
								//CustomPlayerNametags.CustomPlayerNametags(player);
								if (pd.lives == 1) {
									player.sendMessage(translatable("crystalized.game.knockoff.chat.one_life").color(NamedTextColor.RED));
									player.playSound(player, "minecraft:block.note_block.pling", 1, 0.5f);
								}
							}
							cancel();
							return;
						}
					}
					if (!pd.isPlayerDead) {
						cancel();
					}
					pd.setDeathtimer(pd.getDeathtimer() - 1);
				}
			}.runTaskTimer(knockoff.getInstance(), 1, 20);
		} else {
			if (pd.getLives() < 0) {
				// we kick the player if their lives is less than 0. To prevent cheating and to
				// possibly catch bugs where players may die twice
				player.kick(Component.text(
						"You're eliminated from the game but you have somehow died again. and/or your lives is measured in negative numbers! Please report this bug to the Crystalized devs.")
						.color(NamedTextColor.RED));
			}
			player.playSound(player, "crystalized:effect.kill_streak_5", 1, 1);
			Bukkit.getServer().sendMessage(text("[")
					.append(Component.text("\uE103").color(NamedTextColor.RED))
					.append(Component.text("] "))
					.append(pd.cachedRankIcon_small)
					.append(text(" "))
					.append(player.displayName())
					.append(translatable("crystalized.game.knockoff.chat.eliminated")));
			pd.isPlayerDead = true;
			pd.isEliminated = true;
			GameManager.setSpectator(player);
			//The reason it checks if it kicks players at the end of the game is because this is pretty much a checker for self hosting
			//so if it is not a self hosting, then it should kick the players at the end of the game, hence same here it doesn't need it
			//if it is a self hosting thing.
			boolean kickPlayersAtGameEnd  = knockoff.getInstance().getConfig().getBoolean("kick_players_at_game_end");
			if(kickPlayersAtGameEnd){
				try {
					LevelManager.giveExperience(player, 5);
					LevelManager.giveMoney(player, 20);
				} catch (NoClassDefFoundError e) {}
			}
		}
	}

	@EventHandler
	public void onChat(AsyncChatEvent event) {
		Player p = event.getPlayer();
		event.setCancelled(true);
		//this is dumb
		if (knockoff.getInstance().gameManager == null) {
			try {
			Bukkit.getServer().sendMessage(Ranks.getName(Bukkit.getOfflinePlayer(p.getName()))
					.append(Component.text(": "))
					.append(event.message()));
					} catch (NoClassDefFoundError e) {
			Bukkit.getServer().sendMessage(Component.text(p.getName())
					.append(Component.text(": "))
					.append(event.message()));
			}
		} else {
			PlayerData pd = knockoff.getInstance().gameManager.getPlayerData(p);
			if (pd == null) {
				Bukkit.getServer().sendMessage(Component.text(p.getName())
						.append(Component.text(": "))
						.append(event.message()));
				return;
			}
			Bukkit.getServer().sendMessage(pd.cachedRankIcon_small
					.append(text(" "))
					.append(p.displayName())
					.append(Component.text(": "))
					.append(event.message()));
		}
	}

	@EventHandler
	public void PlayerDropItem(PlayerDropItemEvent event) {
		event.setCancelled(true);
	}

	@EventHandler
	public void OnPlayerDisconnect(PlayerConnectionCloseEvent event) {
		if (knockoff.getInstance().gameManager != null) {
			Teams.DisconnectPlayer(event.getPlayerName());
			knockoff.getInstance().gameManager.markPlayerDisconnected(event.getPlayerName());
		}
		if (knockoff.getInstance().gameManager != null && Bukkit.getOnlinePlayers().isEmpty()) {
			Bukkit.getLogger().log(Level.WARNING, "[!] All players have disconnected. The Game will now end.");
            if (knockoff.getInstance().gameManager.state != GameState.END) {
                knockoff.getInstance().gameManager.ForceEndGame();
            }
		}
	}


    @EventHandler
    public void onEntityDeath(EntityDeathEvent e) {
        LivingEntity en = e.getEntity();
        if (en instanceof Player) {return;}
        if (en instanceof Breeze b) {
            e.getDrops().clear();
            if (b.getAttribute(Attribute.MAX_HEALTH).getBaseValue() == 4.0) { //dumb workaround, but this is for the trial key drop for the trial chamber hazard
                if (!(b.getLocation().getY() < -20.0)) {
                    //DropPowerup.DropPowerup(b.getLocation(), "TrialChamberHazardKey");
                    Entity entity = e.getDamageSource().getCausingEntity();
                    if (entity != null) {
                        entity.sendMessage(translatable("crystalized.game.knockoff.hazard.big_breeze"));
                    }
                }
            } else {
                ItemStack item = KnockoffItem.WindCharge.clone();
                item.setAmount(1);
                e.getDrops().add(item);
            }
        }

    }

	@EventHandler
	public void OnPlayerPickupItem(EntityPickupItemEvent event) {
		Player player = (Player) event.getEntity();
		if (knockoff.getInstance().gameManager == null) {
			return;
		}
		if(player.getGameMode() == GameMode.ADVENTURE){
			event.setCancelled(true);
			return;
		}
		PlayerData pd = knockoff.getInstance().gameManager.getPlayerData(player);
		if (pd == null) return;
		pd.powerupscollected++;
		List<Component> component = new ArrayList<>();
		if (pd.cachedRankIcon_full.equals(text(""))) {
			component.add(player.displayName());
		} else {
			component.add(pd.cachedRankIcon_small.append(text(" ")).append(player.displayName()));
		}
		Bukkit.getServer().sendMessage(Component.text("[!] ")
				.append(translatable("crystalized.game.knockoff.chat.pickedup", component))
				.append(event.getItem().getItemStack().effectiveName()));
	}

	@EventHandler
	public void OnPlayerItemInteract(PlayerInteractEvent event) {
		Player player = event.getPlayer();
		Block clickedBlock = event.getClickedBlock();
		if (knockoff.getInstance().gameManager != null
				&& event.getAction() == Action.RIGHT_CLICK_BLOCK
				&& clickedBlock != null
				&& (clickedBlock.getState() instanceof TileStateInventoryHolder
						|| clickedBlock.getType() == Material.ENDER_CHEST)) {
			event.setCancelled(true);
			return;
		}
		if (knockoff.getInstance().gameManager != null && player.getGameMode() == GameMode.ADVENTURE && event.getClickedBlock() != null) {
			event.setCancelled(true);
			return;
		}
		if (knockoff.getInstance().gameManager != null) {
			PlayerData pd = knockoff.getInstance().gameManager.getPlayerData(player);
			if (pd == null) return;
			if (event.getHand() != EquipmentSlot.HAND || event.getItem() == null) {
				return;
			}
			if (!event.getAction().isLeftClick()) {
				ItemMeta im = event.getItem().getItemMeta();
				if (im == null) {return;} //temporary fix to this not counting anything based on Material.COAL
				NamespacedKey item_model = im.getItemModel();
				if ((event.getItem().getType() == Material.COAL && im.hasItemModel() ||
						(event.getItem().getType() == Material.WIND_CHARGE))) {
					if (event.getItem().getType() == Material.COAL && !(item_model.getKey().toLowerCase().contains("orb") || (item_model.getKey().toLowerCase().contains("totem")))) {
						return;
					}
					new BukkitRunnable() {
						@Override
						public void run() {
							if (player.hasCooldown(Material.COAL) || player.hasCooldown(Material.WIND_CHARGE)) {
								pd.powerupsused++;
								if (knockoff.getInstance().DevMode) {
									Bukkit.getServer().sendMessage(Component.text("[DEBUG] ")
											.append(player.displayName())
											.append(Component.text(" has used a powerup")));
								}

							}
							cancel();
						}
					}.runTaskTimer(knockoff.getInstance(), 2, 1);
				}
			}
		} else {
			if (event.getHand() != EquipmentSlot.HAND || event.getItem() == null)
				return;
			if (event.getAction().isRightClick()) {
				if (event.getItem().getType().equals(Material.COAL)) {
					ItemMeta im = event.getItem().getItemMeta();
					if (im.hasItemModel() && im.getItemModel().getKey().equals("ui/leave")) {
						player.kick();
					}
				}
			}
		}
	}

	@EventHandler
	public void OnInventoryMoveItem(InventoryClickEvent event) {
		if (knockoff.getInstance().gameManager == null) {
			event.setCancelled(true);
		}
		//Prevents the spectator from moving items around in inventory.
		if (knockoff.getInstance().gameManager != null && event.getWhoClicked() instanceof Player p && p.getGameMode() == GameMode.ADVENTURE) {
			event.setCancelled(true);
			return;
		}
	}

	@EventHandler
	public void onEntityExplosion(EntityExplodeEvent e) {
		if ((e.getEntity() instanceof WindCharge || e.getEntity() instanceof BreezeWindCharge) && !knockoff.getInstance().getConfig().getBoolean("other.explosive_wind_charges")) {
			return;
		}
		e.setCancelled(true);
		if (knockoff.getInstance().gameManager == null) {return;}
		e.getLocation().createExplosion(null, 1.5F, false, false);
        Component text = e.getEntity().customName();

        if (text == null) {
            for (Block b : e.blockList()) {
                knockoff.getInstance().gameManager.startBreakingCrystal(b, knockoff.getInstance().getRandomNumber(0, 4), knockoff.getInstance().getRandomNumber(11, 16), true);
            }
        } else if (text.equals(text("magma"))) {
            for (Block b : e.blockList()) {
                if (!b.getType().equals(Material.RESIN_BRICKS)) {
                    b.setType(Material.MAGMA_BLOCK);
                }
            }
            //randomly spawn explosive orb for elementals eurption
            switch (knockoff.getInstance().getRandomNumber(1, 8)) {
                case 5 -> {
                    KnockoffItem.DropPowerup(e.getLocation(), "ExplosiveOrb");
                }
            }
        }
	}

    @EventHandler
    public void onSnowballHit(ProjectileHitEvent e) {
        if (knockoff.getInstance().gameManager == null) {return;}
		//makes sure projectiles don't hit players in adventure spectator
		if (e.getHitEntity() instanceof Player p && p.getGameMode() == GameMode.ADVENTURE) {
			e.setCancelled(true);
			return;
		}
        Entity entity = e.getEntity();
        if (entity instanceof Snowball s) {
            Component text = s.customName();
            if (text == null) {return;}
            if (text.equals(text("magma"))) {
                //create fireball for big explosion turning into magma blocks
                knockoff.getInstance().getGameWorld().spawn(s.getLocation(), Fireball.class, fireball -> {
                    fireball.customName(text);
                    fireball.setYield(6);
                    fireball.setVelocity(new Vector(0, -10, 0));
                    fireball.setCustomNameVisible(false);
                });
            }
        }
    }

    @EventHandler
    public void onWaterFlow(FluidLevelChangeEvent e) {
        e.setCancelled(true);
    }

    @EventHandler
    public void onVaultUnlock(VaultChangeStateEvent e) {
    Block b = e.getBlock().getLocation().getBlock();
		try {
			if (e.getNewState().equals(Vault.State.UNLOCKING)) {
				//achievement shit, p will be null if the vault state is EJECTING
      	Player p = e.getPlayer();
				Achievement.getAchievement("ko_unlocker", p).setProgress(100);
			}
		} catch (NoClassDefFoundError error) {}

      if (e.getNewState().equals(Vault.State.EJECTING)) {
			List<String> powerups;
			//moved it up so that it gets data before it becomes a crystal.
		  	Vault data = (Vault) b.getBlockData();
			e.setCancelled(true);
			b.setType(Material.AMETHYST_BLOCK);
			if (data.isOminous()) {
				powerups = Arrays.asList("KnockoutOrb", "ExplosiveOrb", "PoisonOrb", "TrialChamberMace");
			} else {
				powerups = Arrays.asList("WindCharge", "BoostOrb", "WingedOrb");
			}
            for (Player player : Bukkit.getOnlinePlayers()) {
                player.playSound(b.getLocation(), "crystalized:effect.nexus_crystal_destroyed", 1, 1.5F);
            }
            Collections.shuffle(powerups);
            KnockoffItem.DropPowerup(b.getLocation().clone().add(0.5, 1, 0.5), powerups.get(knockoff.getInstance().getRandomNumber(0, powerups.size())));
      }
    }
	//Makes sure that when teleported with a plugin all effects are cleared and needed ones reaply
	//Fixes the bug with levitation in the lobby, and then levitating in the starter as well.
	@EventHandler
	public void playerTeleportEvent(PlayerTeleportEvent event){
		if(!event.getCause().equals(PlayerTeleportEvent.TeleportCause.PLUGIN)){
			return;
		}
		event.getPlayer().clearActivePotionEffects();
		event.getPlayer().addPotionEffect(new PotionEffect(PotionEffectType.HUNGER, PotionEffect.INFINITE_DURATION, 1, false, false, true));
		event.getPlayer().addPotionEffect(new PotionEffect(PotionEffectType.RESISTANCE, PotionEffect.INFINITE_DURATION, 255, false, false, false));
		//Extingishing fire before teleporting to the game area as well
		event.getPlayer().setFireTicks(0);
	}
	//a fix for now when the player ends up spawning in the wall it will move the player up to the surface
	@EventHandler
	public void onPlayerSuffocate(EntityDamageEvent event) {
		if (!(event.getEntity() instanceof Player p)) {
			return;
		}

		if(p.getGameMode() == GameMode.ADVENTURE){
			event.setCancelled(true);
			return;
		}
		//needs to be suffucating in the wall forit to count
		if (event.getCause() != EntityDamageEvent.DamageCause.SUFFOCATION) {
			return;
		}
		if (knockoff.getInstance().gameManager == null) {
			return;
		}
		if (!p.getWorld().equals(knockoff.getInstance().getGameWorld())) {
			return;
		}
		//gets the player location and world
		Location loc = p.getLocation();
		World world = loc.getWorld();
		//gets the z and x location of the exact block, to keep the exact x abd z locatin
		int x = loc.getBlockX();
		int z = loc.getBlockZ();

		//goes through y until the world height
		for (int y = loc.getBlockY(); y < world.getMaxHeight() - 1; y++) {
			//gets the block at feet, head, and the blocks below
			Block feet = world.getBlockAt(x, y, z);
			Block head = world.getBlockAt(x, y + 1, z);
			//Block below = world.getBlockAt(x, y - 1, z);
			//So when head and feet are free and below has a block will teleport a player there
			//if (feet.isPassable() && head.isPassable() && !below.isPassable())
			if (feet.isPassable() && head.isPassable()) {
				//with a little offset to put player in the middle of the block, the pitch and yawn so the player can keep looking the same direction
				//end up slightly higher so not just in a middle of a fight straight away
				p.teleport(new Location(world, x + 0.5, y, z + 0.5, loc.getYaw(), loc.getPitch()));
				//slight levitation to prevent insta death
				//p.addPotionEffect(new PotionEffect(PotionEffectType.LEVITATION, 20, 0, false, true, true));
				p.sendMessage(Component.text("You have been rescured from being inside a wall!").color(NamedTextColor.RED));
				event.setCancelled(true);
				return;
			}
		}
	}
	//Added this to prevent infinity fall before game starts for knockoff
	@EventHandler
	public void onPlayerMove(PlayerMoveEvent e) {
		//Ensures this happens only when game manager is null, so not during the game
		if (knockoff.getInstance().gameManager != null) {
			return;
		}
		//Gets the player
		Player p = e.getPlayer();
		World sourceWorld = knockoff.getInstance().getSourceWorld();
		Location queueSpawn = knockoff.getInstance().mapdata.get_que_spawn(sourceWorld);
		//If player's Y location is beyhond maps death limit, below 70 of the spawn y
		//Teleports the player back to the original spawn location
		if (p.getY() < queueSpawn.getY() - 70) {
			//incase it became not null during it somehow
			if (knockoff.getInstance().gameManager != null) {
				return;
			}
			//teleports player back to quee spawn.
			p.teleport(queueSpawn);
			//makes sure fall distanse is 0
			p.setFallDistance(0);
		}
	}

	//prevents dropping items while player is a spectator.
	@EventHandler
	public void onSpectatorDrop(PlayerDropItemEvent e) {
		Player p = e.getPlayer();
		if (knockoff.getInstance().gameManager != null && p.getGameMode() == GameMode.ADVENTURE) {
			e.setCancelled(true);
		}
	}

	//Prevents spectators from being targeted by mobs
	@EventHandler
	public void onSpectatorTarget(EntityTargetLivingEntityEvent e) {
		if (e.getTarget() instanceof Player p && p.getGameMode() == GameMode.ADVENTURE && knockoff.getInstance().gameManager != null) {
			e.setCancelled(true);
			e.setTarget(null);
		}
	}
	//Prevents any attacks by spectattors like fire balls should not be deflectable at all.
	//client sided may look like deflection has happened, but on everyones elses fire ball travels normaly
	@EventHandler
	public void onSpectatorAttack(PrePlayerAttackEntityEvent e) {
		if (e.getPlayer().getGameMode() == GameMode.ADVENTURE && knockoff.getInstance().gameManager != null) {
			e.setCancelled(true);
		}
	}
	//Prevents any inteaction with entities
	@EventHandler
	public void onSpectatorEntityInteract(PlayerInteractEntityEvent e) {
		if (knockoff.getInstance().gameManager != null && e.getPlayer().getGameMode() == GameMode.ADVENTURE) {
			e.setCancelled(true);
		}
	}
}
