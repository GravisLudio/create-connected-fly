package com.hlysine.create_connected.registries;

import com.hlysine.create_connected.CreateConnected;
import com.hlysine.create_connected.ponder.*;
import com.zurrtum.create.Create;
import com.zurrtum.create.client.infrastructure.ponder.AllCreatePonderTags;
import com.zurrtum.create.client.infrastructure.ponder.scenes.ChuteScenes;
import com.hlysine.create_connected.foundation.registrate.ItemProvider;
import com.zurrtum.create.client.ponder.api.level.PonderLevel;
import com.zurrtum.create.client.ponder.api.registration.*;
import net.minecraft.resources.Identifier;
import org.jetbrains.annotations.NotNull;


public class CCPonderPlugin implements PonderPlugin {
    @Override
    public @NotNull String getModId() {
        return CreateConnected.MODID;
    }

    @Override
    public void registerScenes(PonderSceneRegistrationHelper<Identifier> helper) {
        register(helper);
    }

    @Override
    public void registerTags(PonderTagRegistrationHelper<Identifier> helper) {
        register(helper);
    }

    @Override
    public void registerSharedText(SharedTextRegistrationHelper helper) {
        PonderPlugin.super.registerSharedText(helper);
    }

    @Override
    public void onPonderLevelRestore(PonderLevel ponderLevel) {
        PonderPlugin.super.onPonderLevelRestore(ponderLevel);
    }

    @Override
    public void indexExclusions(IndexExclusionHelper helper) {
        PonderPlugin.super.indexExclusions(helper);
    }

    public static void register(PonderSceneRegistrationHelper<Identifier> helper) {
        PonderSceneRegistrationHelper<ItemProvider> SCENE_HELPER = helper.withKeyFunction(ItemProvider::getId);

        SCENE_HELPER.forComponents(CCBlocks.ENCASED_CHAIN_COGWHEEL)
                .addStoryBoard("chain_cogwheel", ChainCogwheelScenes::chainCogwheelAsRelay, AllCreatePonderTags.KINETIC_RELAYS);
        SCENE_HELPER.forComponents(CCBlocks.CRANK_WHEEL, CCBlocks.LARGE_CRANK_WHEEL)
                .addStoryBoard("crank_wheel", CrankWheelScenes::crankWheel, AllCreatePonderTags.KINETIC_SOURCES);
        SCENE_HELPER.forComponents(CCBlocks.INVERTED_CLUTCH)
                .addStoryBoard("inverted_clutch", InvertedClutchScenes::invertedClutch, AllCreatePonderTags.KINETIC_RELAYS);
        SCENE_HELPER.forComponents(CCBlocks.INVERTED_GEARSHIFT)
                .addStoryBoard("inverted_gearshift", InvertedGearshiftScenes::invertedGearshift, AllCreatePonderTags.KINETIC_RELAYS);
        SCENE_HELPER.forComponents(CCBlocks.PARALLEL_GEARBOX, CCItems.VERTICAL_PARALLEL_GEARBOX)
                .addStoryBoard("parallel_gearbox", ParallelGearboxScenes::parallelGearbox, AllCreatePonderTags.KINETIC_RELAYS);
        SCENE_HELPER.forComponents(CCBlocks.SIX_WAY_GEARBOX, CCItems.VERTICAL_SIX_WAY_GEARBOX)
                .addStoryBoard("six_way_gearbox", SixWayGearboxScenes::sixWayGearbox, AllCreatePonderTags.KINETIC_RELAYS);
        SCENE_HELPER.forComponents(CCBlocks.KINETIC_BRIDGE)
                .addStoryBoard("kinetic_bridge", KineticBridgeScene::kineticBridge, AllCreatePonderTags.KINETIC_RELAYS);
        SCENE_HELPER.forComponents(CCBlocks.KINETIC_BATTERY, CCItems.CHARGED_KINETIC_BATTERY)
                .addStoryBoard("kinetic_battery", KineticBatteryScene::kineticBattery, AllCreatePonderTags.KINETIC_SOURCES, AllCreatePonderTags.KINETIC_APPLIANCES)
                .addStoryBoard("kinetic_battery_chaining", KineticBatteryScene::kineticBatteryChaining, AllCreatePonderTags.KINETIC_SOURCES, AllCreatePonderTags.KINETIC_APPLIANCES)
                .addStoryBoard("kinetic_battery_automation", KineticBatteryScene::kineticBatteryAutomation, AllCreatePonderTags.KINETIC_SOURCES, AllCreatePonderTags.KINETIC_APPLIANCES);
        SCENE_HELPER.forComponents(CCBlocks.SEQUENCED_PULSE_GENERATOR)
                .addStoryBoard("sequenced_pulse_generator", SequencedPulseGeneratorScenes::pulseGenerator, AllCreatePonderTags.REDSTONE);
        SCENE_HELPER.forComponents(CCItems.LINKED_TRANSMITTER)
                .addStoryBoard("linked_transmitter", LinkedTransmitterScenes::linkedTransmitter, AllCreatePonderTags.REDSTONE);
        SCENE_HELPER.forComponents(CCBlocks.INVENTORY_ACCESS_PORT)
                .addStoryBoard("inventory_access_port", InventoryAccessPortScenes::inventoryAccessPort, AllCreatePonderTags.LOGISTICS);
        SCENE_HELPER.forComponents(CCBlocks.INVENTORY_BRIDGE)
                .addStoryBoard("inventory_bridge", InventoryBridgeScenes::inventoryBridge, AllCreatePonderTags.LOGISTICS)
                .addStoryBoard("inventory_bridge_filter", InventoryBridgeScenes::filtering, AllCreatePonderTags.LOGISTICS);
        SCENE_HELPER.forComponents(CCBlocks.BRASS_CHUTE)
                .addStoryBoard(Identifier.fromNamespaceAndPath(Create.MOD_ID, "chute/downward"), ChuteScenes::downward, AllCreatePonderTags.LOGISTICS)
                .addStoryBoard(Identifier.fromNamespaceAndPath(Create.MOD_ID, "chute/upward"), ChuteScenes::upward);
        SCENE_HELPER.forComponents(CCBlocks.DASHBOARD)
                .addStoryBoard("dashboard", DashboardScenes::dashboard, AllCreatePonderTags.DISPLAY_TARGETS);
    }

    public static void register(PonderTagRegistrationHelper<Identifier> helper) {
        PonderTagRegistrationHelper<ItemProvider> TAG_HELPER = helper.withKeyFunction(ItemProvider::getId);

        TAG_HELPER.addToTag(AllCreatePonderTags.KINETIC_SOURCES)
                .add(CCBlocks.CRANK_WHEEL)
                .add(CCBlocks.KINETIC_BATTERY);
        TAG_HELPER.addToTag(AllCreatePonderTags.KINETIC_APPLIANCES)
                .add(CCBlocks.KINETIC_BATTERY);
        TAG_HELPER.addToTag(AllCreatePonderTags.KINETIC_RELAYS)
                .add(CCBlocks.ENCASED_CHAIN_COGWHEEL)
                .add(CCBlocks.INVERTED_CLUTCH)
                .add(CCBlocks.INVERTED_GEARSHIFT)
                .add(CCBlocks.PARALLEL_GEARBOX)
                .add(CCBlocks.SIX_WAY_GEARBOX)
                .add(CCBlocks.KINETIC_BRIDGE);
        TAG_HELPER.addToTag(AllCreatePonderTags.REDSTONE)
                .add(CCBlocks.SEQUENCED_PULSE_GENERATOR)
                .add(CCItems.LINKED_TRANSMITTER);
        TAG_HELPER.addToTag(AllCreatePonderTags.LOGISTICS)
                .add(CCBlocks.INVENTORY_ACCESS_PORT)
                .add(CCBlocks.INVENTORY_BRIDGE);
        TAG_HELPER.addToTag(AllCreatePonderTags.DISPLAY_TARGETS)
                .add(CCBlocks.DASHBOARD);
    }
}
