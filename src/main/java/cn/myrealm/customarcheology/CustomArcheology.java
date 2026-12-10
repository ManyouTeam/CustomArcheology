package cn.myrealm.customarcheology;

import cn.myrealm.customarcheology.commands.MainCommand;
import cn.myrealm.customarcheology.commands.subcommands.*;
import cn.myrealm.customarcheology.enums.Config;
import cn.myrealm.customarcheology.enums.Messages;
import cn.myrealm.customarcheology.hooks.BetterStructuresHook;
import cn.myrealm.customarcheology.hooks.craftengine.CraftEngineResourceInstaller;
import cn.myrealm.customarcheology.hooks.craftengine.CraftEngineSupport;
import cn.myrealm.customarcheology.listeners.bukkit.*;
import cn.myrealm.customarcheology.listeners.protocol.DigListener;
import cn.myrealm.customarcheology.managers.BaseManager;
import cn.myrealm.customarcheology.managers.managers.*;
import cn.myrealm.customarcheology.managers.managers.system.DatabaseManager;
import cn.myrealm.customarcheology.managers.managers.system.LanguageManager;
import cn.myrealm.customarcheology.managers.managers.system.TextureManager;
import cn.myrealm.customarcheology.mechanics.cores.BlockMode;
import cn.myrealm.customarcheology.utils.CommonUtil;
import com.github.retrooper.packetevents.PacketEvents;
import org.bukkit.Bukkit;
import org.bukkit.Particle;
import org.bukkit.entity.EntityType;
import org.bukkit.plugin.java.JavaPlugin;

import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Random;

/**
 * @author rzt1020
 */
public final class CustomArcheology extends JavaPlugin {

    private BlockMode blockMode;

    private boolean craftEngineAvailable;

    @Override
    public void onLoad() {
        plugin = this;
        if (Bukkit.getPluginManager().getPlugin("CraftEngine") != null) {
            try {
                CraftEngineSupport.register();
                craftEngineAvailable = true;
            } catch (LinkageError | RuntimeException exception) {
                getLogger().severe("Could not register CraftEngine behavior (requires CE 26.8.2): " + exception);
            }
        }
    }

    public static CustomArcheology plugin;

    private final List<BaseManager> managers = new ArrayList<>();

    public static final Random RANDOM = new Random();

    public static boolean canUseStructure = false;

    public static int yearVersion;

    public static int majorVersion;

    public static int minorVersion;

    @Override
    public void onEnable() {
        plugin = this;

        try {
            String[] versionParts = Bukkit.getBukkitVersion().split("-")[0].split("\\.");
            yearVersion = versionParts.length > 0 && versionParts[0].matches("\\d+") ? Integer.parseInt(versionParts[0]) : 1;
            majorVersion = versionParts.length > 1 && versionParts[1].matches("\\d+") ? Integer.parseInt(versionParts[1]) : 0;
            minorVersion = versionParts.length > 2 && versionParts[2].matches("\\d+") ? Integer.parseInt(versionParts[2]) : 0;
        } catch (Throwable throwable) {
            Bukkit.getConsoleSender().sendMessage("§x§9§8§F§B§9§8[CustomArcheology] §cError: Can not get your Minecraft version! Default set to 1.0.0.");
        }
        outputDefaultFiles();
        reloadConfig();

        try {
            blockMode = BlockMode.parse(getConfig().getString("archeology.mode", "legacy"));
            if (blockMode == BlockMode.CRAFTENGINE
                    && (!craftEngineAvailable || !Bukkit.getPluginManager().isPluginEnabled("CraftEngine"))) {
                throw new IllegalStateException("CraftEngine mode requires CraftEngine 26.8.2 with successful behavior registration");
            }
            if (blockMode == BlockMode.CRAFTENGINE
                    && getConfig().getBoolean("archeology.craftengine.auto-install", true)) {
                int installed = new CraftEngineResourceInstaller(this).install();
                getLogger().info("Installed " + installed + " block definitions into CraftEngine resources.");
            }
        } catch (RuntimeException | java.io.IOException exception) {
            getLogger().severe(exception.getMessage());
            Bukkit.getPluginManager().disablePlugin(this);
            return;
        }

        initPlugin();
        registerDefaultListeners();
        registerDefaultCommands();
        if (craftEngineAvailable) {
            CraftEngineSupport.enable();
        }

        if (LocateManager.enableThis()) {
            managers.add(new LocateManager(this));
        }
        canUseStructure = CommonUtil.checkClass("org.bukkit.Chunk", "getStructures");
        if (!canUseStructure) {
            Bukkit.getConsoleSender().sendMessage("§x§9§8§F§B§9§8[CustomArcheology] §6Warning: Can not register structure type generate method" +
                    " in this server. Try to update your server core jar to LATEST 1.20.4 or Minecraft 1.20.4 newer version to fix.");
        }
        Bukkit.getConsoleSender().sendMessage("§x§9§8§F§B§9§8[CustomArcheology] §fYour server version is: " + yearVersion + "." + majorVersion + "." + minorVersion + "!");
        Bukkit.getConsoleSender().sendMessage(Messages.ENABLE_MESSAGE.getMessageWithPrefix());
    }

    @Override
    public void onDisable() {
        disablePlugin();
    }

    public void reloadPlugin() {
        reloadConfig();
        if (BlockMode.parse(getConfig().getString("archeology.mode", "legacy")) != blockMode) {
            throw new IllegalStateException("Changing archeology.mode requires a server restart");
        }
        disablePlugin();
        initPlugin();
    }

    public void initPlugin() {
        CustomArcheology.plugin.reloadConfig();
        managers.clear();
        managers.add(new DatabaseManager(this));
        managers.add(new LanguageManager(this));
        managers.add(new TextureManager(this));
        managers.add(new HookManager(this));
        managers.add(new PlayerManager(this));
        managers.add(new ActionManager(this));
        managers.add(new LootManager(this));
        managers.add(new BlockManager(this));
        managers.add(new ChunkManager(this));
        managers.add(new ToolManager(this));
    }

    public void disablePlugin() {
        for (BaseManager manager : managers) {
            manager.disable();
        }
    }

    public void registerDefaultListeners() {
        // Protocol Listener
        new DigListener(this).registerProtocolListener();
        PacketEvents.getAPI().init();
        // Bukkit Listener
        new PlayerListener(this).registerBukkitListener();
        new PlaceListener(this).registerBukkitListener();
        new BreakListener(this).registerBukkitListener();
        new BrushListener(this).registerBukkitListener();
        new BlockLifecycleListener(this).registerBukkitListener();
        new ItemListener(this).registerBukkitListener();
        // Hook Listener
        if (CommonUtil.checkPluginLoad("BetterStructures") && Config.HOOK_BETTERSTRUCTURES.asBoolean()) {
            Bukkit.getConsoleSender().sendMessage("§x§9§8§F§B§9§8[CustomArcheology] §fHooking into BetterStructures...");
            new BetterStructuresHook(this).registerBukkitListener();
        }
    }
    public void registerDefaultCommands() {
        MainCommand command = new MainCommand();
        command.registerSubCommand(new HelpCommand());
        command.registerSubCommand(new ReloadCommand());
        command.registerSubCommand(new GiveCommand());
        command.registerSubCommand(new GenerateItemFormatCommand());
        command.registerSubCommand(new ArchifyCommand());
        command.registerSubCommand(new DeArchifyCommand());
        command.registerSubCommand(new PlaceCommand());
        command.registerSubCommand(new RemoveBlockCommand());
        //noinspection ConstantConditions
        getCommand("customarcheology").setExecutor(command);
        //noinspection ConstantConditions
        getCommand("customarcheology").setTabCompleter(command);
    }

    static final List<String> FILES = Arrays.asList(
            "pack/pack.mcmeta",
            "pack/pack.png",
            "pack/assets/minecraft/models/item/brush_brushing_0.json",
            "pack/assets/minecraft/models/item/brush_brushing_1.json",
            "pack/assets/minecraft/models/item/brush_brushing_2.json",
            "pack/assets/minecraft/models/item/brush_brushing_3.json",
            "pack/assets/minecraft/models/item/brush_brushing_4.json",
            "pack/assets/minecraft/models/item/brush_brushing_5.json",
            "pack/assets/minecraft/models/item/brush_brushing_6.json",
            "pack/assets/minecraft/models/item/brush_brushing_7.json",
            "pack/assets/minecraft/models/item/brush_brushing_8.json",
            "pack/assets/minecraft/models/item/brush_brushing_9.json",
            "pack/assets/minecraft/models/item/brush_brushing_10.json",
            "blocks/suspicious_stone.yml",
            "blocks/suspicious_netherrack.yml",
            "blocks/suspicious_end_stone.yml",
            "blocks/suspicious_dirt.yml",
            "blocks/suspicious_deepslate.yml",
            "blocks/suspicious_sculk.yml",
            "tools/diamond_brush.yml",
            "tools/netherite_brush.yml",
            "tools/archaeological_shovel.yml",
            "tools/diamond_archaeological_shovel.yml",
            "tools/netherite_archaeological_shovel.yml",
            "textures/blocks/suspicious_stone_0.png",
            "textures/blocks/suspicious_stone_1.png",
            "textures/blocks/suspicious_stone_2.png",
            "textures/blocks/suspicious_stone_3.png",
            "textures/blocks/suspicious_netherrack_0.png",
            "textures/blocks/suspicious_netherrack_1.png",
            "textures/blocks/suspicious_netherrack_2.png",
            "textures/blocks/suspicious_netherrack_3.png",
            "textures/blocks/suspicious_dirt_0.png",
            "textures/blocks/suspicious_dirt_1.png",
            "textures/blocks/suspicious_dirt_2.png",
            "textures/blocks/suspicious_dirt_3.png",
            "textures/blocks/suspicious_end_stone_0.png",
            "textures/blocks/suspicious_end_stone_1.png",
            "textures/blocks/suspicious_end_stone_2.png",
            "textures/blocks/suspicious_end_stone_3.png",
            "textures/blocks/suspicious_deepslate_0.png",
            "textures/blocks/suspicious_deepslate_1.png",
            "textures/blocks/suspicious_deepslate_2.png",
            "textures/blocks/suspicious_deepslate_3.png",
            "textures/blocks/suspicious_sculk_0.png",
            "textures/blocks/suspicious_sculk_1.png",
            "textures/blocks/suspicious_sculk_2.png",
            "textures/blocks/suspicious_sculk_3.png",
            "textures/blocks/suspicious_sculk_0.png.mcmeta",
            "textures/blocks/suspicious_sculk_1.png.mcmeta",
            "textures/blocks/suspicious_sculk_2.png.mcmeta",
            "textures/blocks/suspicious_sculk_3.png.mcmeta",
            "textures/tools/archaeological_shovel.png",
            "textures/tools/diamond_archaeological_shovel.png",
            "textures/tools/netherite_archaeological_shovel.png",
            "textures/tools/diamond_brush.png",
            "textures/tools/netherite_brush.png",
            "languages/en_US.yml",
            "languages/zh_CN.yml",
            "loottables/stone.yml",
            "loottables/netherite_tool.yml",
            "config.yml");
    static final List<String> FILES_LOW_VERSION = Arrays.asList(
            "pack/assets/minecraft/models/block/barrier.json",
            "pack/assets/minecraft/textures/item/nothing.png");
    public void outputDefaultFiles() {
        FILES.forEach(file -> {
            try {
                if (!Files.exists(Paths.get(getDataFolder().getPath() + "/" + file))) {
                    if (!Config.CONFIG_FILES_GENERATE_DEFAULT_FILES.asBoolean()) {
                        if (file.startsWith("textures") || file.startsWith("blocks") || file.startsWith("tools")) {
                            return;
                        }
                    }
                    saveResource(file, false);
                }
            } catch (Exception e) {
                String[] names = file.split("/");
                Bukkit.getConsoleSender().sendMessage("§x§9§8§F§B§9§8[CustomArcheology] §fCan not output default config file: " + names[names.length - 1]);
            }
        });
        if (CommonUtil.getMinorVersion(20, 2)) {
            FILES_LOW_VERSION.forEach(file -> {
                try {
                    if (!Files.exists(Paths.get(getDataFolder().getPath() + "/" + file))) {
                        saveResource(file, false);
                    }
                } catch (Exception e) {
                    String[] names = file.split("/");
                    Bukkit.getConsoleSender().sendMessage("§x§9§8§F§B§9§8[CustomArcheology] §fCan not output default config file: " + names[names.length - 1]);
                }
            });
        }
    }

    public static Particle getCorrectParticle() {
        if (CommonUtil.getMinorVersion(20, 5)) {
            return Particle.BLOCK;
        } else {
            return Particle.BLOCK_DUST;
        }
    }

    public static EntityType getEntityType() {
        if (CommonUtil.getMinorVersion(20, 5)) {
            return EntityType.ITEM;
        } else {
            return EntityType.DROPPED_ITEM;
        }
    }

    public BlockMode getBlockMode() {
        return blockMode;
    }

    public boolean isCraftEngineAvailable() {
        return craftEngineAvailable;
    }
}
