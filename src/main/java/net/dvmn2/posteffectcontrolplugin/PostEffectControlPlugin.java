package net.dvmn2.posteffectcontrolplugin;

import io.papermc.paper.plugin.lifecycle.event.types.LifecycleEvents;
import net.dvmn2.posteffectcontrolplugin.api.PostEffectApi;
import net.dvmn2.posteffectcontrolplugin.command.PostEffectCommand;
import net.dvmn2.posteffectcontrolplugin.listener.ClientMessageListener;
import net.dvmn2.posteffectcontrolplugin.listener.PostEffectListener;
import org.bukkit.plugin.ServicePriority;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.List;
import java.util.function.Supplier;

/**
 * Entry point: wires the managers, listeners, command and API together.
 */
public final class PostEffectControlPlugin extends JavaPlugin {

    private volatile PostEffectSettings settings;
    private volatile EffectRegistry registry;
    private EffectManager effectManager;
    private ResourceControlBridge bridge;
    private SyncManager syncManager;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        reloadSettings();
        Supplier<PostEffectSettings> settingsSupplier = () -> settings;
        Supplier<EffectRegistry> registrySupplier = () -> registry;

        effectManager = new EffectManager(this, settingsSupplier, registrySupplier);
        effectManager.load();
        bridge = new ResourceControlBridge(this, settingsSupplier, effectManager);
        syncManager = new SyncManager(this, settingsSupplier, registrySupplier, effectManager, bridge);

        getServer().getMessenger().registerOutgoingPluginChannel(this, SyncManager.SYNC_CHANNEL);
        ClientMessageListener messageListener = new ClientMessageListener(this, syncManager);
        getServer().getMessenger().registerIncomingPluginChannel(this, SyncManager.STATUS_CHANNEL, messageListener);
        getServer().getMessenger().registerIncomingPluginChannel(this, SyncManager.CAPS_CHANNEL, messageListener);
        getServer().getPluginManager().registerEvents(new PostEffectListener(syncManager), this);

        PostEffectCommand command = new PostEffectCommand(this, settingsSupplier, registrySupplier, effectManager,
                syncManager, bridge);
        getLifecycleManager().registerEventHandler(LifecycleEvents.COMMANDS, event ->
                event.registrar().register(command.build(), "Manage post-processing effects of players",
                        List.of("posteffect", "postfx")));

        getServer().getServicesManager().register(PostEffectApi.class,
                new PostEffectApiImpl(effectManager, syncManager), this, ServicePriority.Normal);

        effectManager.start();
        syncManager.start();

        getLogger().info("Enabled. Built-in effects: " + registry.getBuiltinCount()
                + ", presets: " + registry.getPresetCount()
                + ", resource pack bindings: " + settings.resourcePacks().size() + ".");
    }

    @Override
    public void onDisable() {
        if (syncManager != null) {
            syncManager.shutdown();
        }
        if (effectManager != null) {
            effectManager.shutdown();
        }
    }

    /**
     * Re-reads config.yml and effects.yml and resends the layers to everyone.
     */
    public void reloadAll() {
        reloadConfig();
        reloadSettings();
        effectManager.reload();
        bridge.onSettingsReloaded();
        syncManager.syncAll(true);
    }

    private void reloadSettings() {
        settings = PostEffectSettings.parse(getConfig(), getLogger());
        registry = EffectRegistry.parse(getConfig(), getLogger());
        Lang.setLanguage(settings.language());
    }
}
