package com.hlysine.create_connected.gametest;

import com.hlysine.create_connected.content.goggleslot.GoggleSlot;
import com.hlysine.create_connected.mixin.goggleslot.AbstractContainerScreenAccessor;
import com.hlysine.create_connected.registries.CCBlockEntityTypes;
import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.systems.RenderSystem;
import com.hlysine.create_connected.registries.CCBlocks;
import com.hlysine.create_connected.registries.CCSequencerInstructions;
import com.zurrtum.create.AllBlocks;
import com.zurrtum.create.client.catnip.gui.ScreenOpener;
import com.zurrtum.create.client.ponder.foundation.PonderIndex;
import com.zurrtum.create.client.ponder.foundation.PonderScene;
import com.zurrtum.create.client.ponder.foundation.ui.PonderUI;
import com.zurrtum.create.client.content.kinetics.transmission.sequencer.SequencedGearshiftScreen;
import com.zurrtum.create.content.kinetics.chainDrive.ChainDriveBlock;
import com.zurrtum.create.content.kinetics.transmission.sequencer.Instruction;
import com.zurrtum.create.content.kinetics.transmission.sequencer.InstructionSpeedModifiers;
import com.zurrtum.create.content.kinetics.transmission.sequencer.SequencedGearshiftBlockEntity;
import com.zurrtum.create.client.flywheel.api.backend.BackendManager;
import com.zurrtum.create.client.flywheel.api.visualization.VisualizerRegistry;
import com.zurrtum.create.client.flywheel.impl.FabricFlwConfig;
import com.zurrtum.create.client.flywheel.impl.FlwConfig;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.fabric.api.client.screen.v1.ScreenMouseEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.input.MouseButtonInfo;
import net.minecraft.client.renderer.block.dispatch.BlockStateModelPart;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

import org.spongepowered.asm.mixin.MixinEnvironment;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.Vector;

/**
 * Real-client test: starts Minecraft with the real Create Fly, builds a world, and draws every
 * Connected block that has a block entity twice — once through Flywheel's visuals and once with
 * Flywheel off, through the block entity renderers. Those are the two paths PORTING.md warns are
 * not both covered by playing normally.
 *
 * <p>Getting as far as the world at all is the first check: Create Fly 26.2-6.0.9-2 removed
 * {@code EncasedCogVisual}, and the client used to die in {@code CreateConnectedClient} before the
 * title screen. A renderer that throws crashes the client, which fails the test; the screenshots in
 * {@code build/run/clientGameTest/screenshots} are for looking at, the log markers {@code [CC-TEST]}
 * for the verdict.
 *
 * <p>Run with {@code tools/run-client-test.ps1} (it refuses while Minecraft is open or RAM is low),
 * or {@code gradlew runClientGameTest --offline}.
 */
public class ConnectedClientTests implements FabricClientGameTest {
    private static final double EYE = 1.62;
    private static final int FLOOR = 200;
    /** The chain cogwheels sit one per axis, each driven by a creative motor on its negative side. */
    private static final int COGWHEEL_Z = 0;
    private static final int GALLERY_Z = 5;
    private static final int GALLERY_COLUMNS = 12;
    private static final int ROW_X = 9;
    private static final int ROW_Z = -1;
    /** Blocks that only differ from Create's clutch and gearshift in the texture on their sides. */
    private static final Set<String> OWN_SIDE_TEXTURE = Set.of("brake", "centrifugal_clutch", "freewheel_clutch",
            "inverted_clutch", "inverted_gearshift", "overstress_clutch");
    private static final Set<String> OTHER_MODS_CATALYSTS = Set.of("fan_ending_catalyst_dragons_breath", "fan_enriched_catalyst",
            "fan_glooming_catalyst", "fan_soul_stripping_catalyst", "fan_transmutation_catalyst");
    private static final String OFF_BACKEND = "flywheel:off";

    private final List<String> failures = new ArrayList<>();

    @FunctionalInterface
    private interface Step {
        void run() throws Exception;
    }

    @Override
    public void runTest(ClientGameTestContext context) {
        step("visual registered for the encased chain cogwheel", () -> expect(
                context.computeOnClient(mc -> VisualizerRegistry.getVisualizer(CCBlockEntityTypes.ENCASED_CHAIN_COGWHEEL.get()) != null),
                "no Flywheel visualizer for encased_chain_cogwheel"));

        // Loads every mixin target now: a mixin whose target moved fails here instead of the first time a
        // player does whatever loads that class.
        step("every mixin applies", () -> MixinEnvironment.getCurrentEnvironment().audit());

        try (TestSingleplayerContext singleplayer = context.worldBuilder().create()) {
            TestServerContext server = singleplayer.getServer();
            context.waitTicks(40);
            context.getInput().resizeWindow(1280, 760);
            server.runCommand("gamerule send_command_feedback false");
            context.runOnClient(mc -> {
                if (!mc.gui.hud.isHidden())
                    mc.gui.hud.toggle();
                mc.options.getSoundSourceOptionInstance(SoundSource.MASTER).set(0.0);
            });
            step("goggle slot: shift-click in the inventory", () -> shiftClickGoggles(context, server));
            if ("goggles".equals(System.getenv("CC_TEST_ONLY")))
                return;
            log("graphics: " + context.computeOnClient(mc -> RenderSystem.getDevice().getDeviceInfo().toString()));
            server.runCommand("gamemode spectator @p");
            server.runCommand("difficulty peaceful");
            server.runCommand("time set noon");
            server.runCommand("weather clear");
            server.runCommand("fill -4 " + (FLOOR + 1) + " -6 28 " + (FLOOR + 12) + " 26 air");
            server.runCommand("fill -4 " + FLOOR + " -6 28 " + FLOOR + " 26 stone");

            step("place the chain cogwheels", () -> placeCogwheels(server));
            step("place a joined row of chain cogwheels", () -> placeCogwheelRow(server));
            step("place the gallery", () -> placeGallery(server));
            step("every block state wears its own textures", () -> checkSprites(context));
            context.waitTicks(40);

            step("sequenced gearshift screen with Connected's instructions", () -> openGearshiftScreen(context, server));

            step("ponder scenes", () -> playPonderScenes(context));

            try {
                for (String backend : new String[] { FlwConfig.DEFAULT_BACKEND_STR, OFF_BACKEND }) {
                    step("draw with backend " + backend, () -> drawWith(context, singleplayer, server, backend));
                }
            } finally {
                // The command writes the choice to config/flywheel-client.json: leave it as it was found.
                setBackend(context, FlwConfig.DEFAULT_BACKEND_STR);
            }
        }

        context.waitTicks(40);
        step("game log has no errors from Connected", this::checkGameLog);

        if (failures.isEmpty()) {
            log("ALL OK");
            return;
        }
        log("FAILED CHECKS (" + failures.size() + "):");
        failures.forEach(f -> log("  - " + f));
        throw new AssertionError(failures.size() + " check(s) failed, first: " + failures.getFirst());
    }

    /** The real inventory screen with the real cursor over the goggles: vanilla would send the goggles to the helmet slot. */
    private void shiftClickGoggles(ClientGameTestContext context, TestServerContext server) throws Exception {
        server.runCommand("gamemode survival @p");
        server.runCommand("clear @p");
        server.runCommand("item replace entity @p hotbar.0 with create:goggles");
        context.waitTicks(10);
        context.runOnClient(mc -> mc.gui.setScreen(new InventoryScreen(mc.player)));
        context.waitTicks(5);
        double[] at = context.computeOnClient(mc -> {
            AbstractContainerScreenAccessor screen = (AbstractContainerScreenAccessor) mc.gui.screen();
            double scale = mc.getWindow().getGuiScale();
            // Vanilla's first hotbar slot is at (8, 142); aim at its middle.
            return new double[] { (screen.create_connected$getLeftPos() + 16) * scale, (screen.create_connected$getTopPos() + 150) * scale };
        });
        context.getInput().setCursorPos(at[0], at[1]);
        context.waitTicks(5);
        context.takeScreenshot("goggle-slot-before");
        // The harness moves the real cursor, but its mouse buttons never carry the shift modifier, so the
        // click goes in through the event our slot listens to.
        boolean ours = context.computeOnClient(mc -> {
            Screen screen = mc.gui.screen();
            double scale = mc.getWindow().getGuiScale();
            MouseButtonEvent click = new MouseButtonEvent(at[0] / scale, at[1] / scale, new MouseButtonInfo(InputConstants.MOUSE_BUTTON_LEFT, InputConstants.MOD_SHIFT));
            return !ScreenMouseEvents.allowMouseClick(screen).invoker().allowMouseClick(screen, click);
        });
        expect(ours, "the goggle slot did not claim a shift-click on goggles");
        context.waitTicks(10);
        context.takeScreenshot("goggle-slot-after");
        String worn = server.computeOnServer(s -> {
            var player = s.getPlayerList().getPlayers().getFirst();
            return GoggleSlot.get(player) + " / helmet " + player.getItemBySlot(EquipmentSlot.HEAD);
        });
        log("goggle slot holds " + worn);
        expect(worn.equals("1 create:goggles / helmet 0 minecraft:air"), "the goggles did not go to the goggle slot: " + worn);
        context.runOnClient(mc -> mc.gui.setScreen(null));
        context.waitTicks(5);
    }

    private static void placeCogwheels(TestServerContext server) throws Exception {
        server.runOnServer(s -> {
            ServerLevel level = s.overworld();
            int x = 0;
            for (Direction.Axis axis : Direction.Axis.values()) {
                BlockPos cog = new BlockPos(x, FLOOR + 2, COGWHEEL_Z);
                Direction feed = Direction.get(Direction.AxisDirection.POSITIVE, axis);
                level.setBlockAndUpdate(cog.relative(feed.getOpposite()),
                        AllBlocks.CREATIVE_MOTOR.defaultBlockState().setValue(BlockStateProperties.FACING, feed));
                level.setBlockAndUpdate(cog,
                        CCBlocks.ENCASED_CHAIN_COGWHEEL.get().defaultBlockState().setValue(BlockStateProperties.AXIS, axis));
                x += 3;
            }
        });
    }

    /** Three chain cogwheels side by side: the end and middle parts have models of their own. */
    private void placeCogwheelRow(TestServerContext server) throws Exception {
        List<String> parts = server.computeOnServer(s -> {
            ServerLevel level = s.overworld();
            BlockState cog = CCBlocks.ENCASED_CHAIN_COGWHEEL.get().defaultBlockState().setValue(BlockStateProperties.AXIS, Direction.Axis.Y);
            for (int i = 0; i < 3; i++) {
                BlockPos pos = new BlockPos(ROW_X + i, FLOOR + 1, ROW_Z);
                level.setBlockAndUpdate(pos, Block.updateFromNeighbourShapes(cog, level, pos));
            }
            List<String> found = new ArrayList<>();
            for (int i = 0; i < 3; i++)
                found.add(level.getBlockState(new BlockPos(ROW_X + i, FLOOR + 1, ROW_Z)).getValue(ChainDriveBlock.PART).getSerializedName());
            return found;
        });
        log("chain cogwheel row: " + parts);
        expect(parts.contains("middle") && parts.contains("start") && parts.contains("end"), "the chain cogwheels did not join: " + parts);
    }

    /**
     * Our models borrow parents and textures from Create, and Create Fly renames both between
     * builds without anything failing: a texture that is gone draws magenta, and a texture key the
     * parent stopped reading draws Create's own clutch on every one of ours. Looks at the baked quads.
     */
    private void checkSprites(ClientGameTestContext context) {
        List<String> problems = context.computeOnClient(mc -> {
            List<String> bad = new ArrayList<>();
            for (Block block : BuiltInRegistries.BLOCK) {
                Identifier id = BuiltInRegistries.BLOCK.getKey(block);
                // The catalysts for other mods' blocks use those mods' textures, absent here.
                if (!id.getNamespace().equals("create_connected") || OTHER_MODS_CATALYSTS.contains(id.getPath()))
                    continue;
                for (BlockState state : block.getStateDefinition().getPossibleStates()) {
                    Set<String> sprites = new TreeSet<>();
                    List<BlockStateModelPart> parts = new ArrayList<>();
                    mc.getModelManager().getBlockStateModelSet().get(state).collectParts(RandomSource.create(0), parts);
                    for (BlockStateModelPart part : parts) {
                        part.getQuads(null).forEach(q -> sprites.add(q.materialInfo().sprite().contents().name().toString()));
                        for (Direction side : Direction.values())
                            part.getQuads(side).forEach(q -> sprites.add(q.materialInfo().sprite().contents().name().toString()));
                    }
                    if (sprites.stream().anyMatch(n -> n.contains("missingno")))
                        bad.add(state + " has a missing texture");
                    if (OWN_SIDE_TEXTURE.contains(id.getPath()) && sprites.stream().noneMatch(n -> n.startsWith("create_connected:block/" + id.getPath())))
                        bad.add(state + " does not show its own texture: " + sprites);
                }
            }
            return bad;
        });
        problems.stream().limit(8).forEach(p -> log("sprites: " + p));
        expect(problems.isEmpty(), problems.size() + " block state(s) with the wrong texture (see the [CC-TEST] sprites lines above)");
    }

    /**
     * Connected appends three instructions to Create Fly's enum, and Create Fly's gearshift screen
     * decides each row's fields with switches over that enum -- one of them with no default branch.
     * Opening the screen with all three in it must neither throw nor show Create's fields for them.
     */
    private void openGearshiftScreen(ClientGameTestContext context, TestServerContext server) throws Exception {
        BlockPos pos = new BlockPos(0, FLOOR + 1, -4);
        server.runOnServer(s -> s.overworld().setBlockAndUpdate(pos, AllBlocks.SEQUENCED_GEARSHIFT.defaultBlockState()));
        context.waitTicks(10);
        boolean opened = context.computeOnClient(mc -> {
            if (!(mc.level.getBlockEntity(pos) instanceof SequencedGearshiftBlockEntity be))
                return false;
            Vector<Instruction> list = be.getInstructions();
            list.clear();
            list.add(new Instruction(CCSequencerInstructions.TURN_TIME, 30));
            list.add(new Instruction(CCSequencerInstructions.TURN_AWAIT, InstructionSpeedModifiers.FORWARD, -1));
            list.add(new Instruction(CCSequencerInstructions.LOOP));
            ScreenOpener.open(new SequencedGearshiftScreen(be));
            return true;
        });
        expect(opened, "no sequenced gearshift block entity on the client to open");
        context.waitTicks(20);
        context.takeScreenshot("sequenced-gearshift-screen");
        expect(context.computeOnClient(mc -> mc.gui.screen() instanceof SequencedGearshiftScreen), "the gearshift screen closed by itself");
        context.runOnClient(mc -> ScreenOpener.open(null));
        context.waitTicks(5);
    }

    /**
     * Runs every Connected ponder scene to its end and counts the blocks its schematic placed. A
     * schematic in an outdated palette format loads as an empty one, with nothing in the log.
     */
    private void playPonderScenes(ClientGameTestContext context) throws Exception {
        List<Identifier> ids = context.computeOnClient(mc -> PonderIndex.getSceneAccess().getRegisteredEntries().stream()
                .map(Map.Entry::getKey).filter(id -> id.getNamespace().equals("create_connected")).distinct().toList());
        expect(!ids.isEmpty(), "no ponder scenes registered");
        List<String> problems = new ArrayList<>();
        int total = 0;
        for (Identifier id : ids) {
            List<String> results = context.computeOnClient(mc -> {
                List<String> out = new ArrayList<>();
                for (PonderScene scene : PonderIndex.getSceneAccess().compile(id)) {
                    int blocks = 0;
                    for (BlockPos p : BlockPos.betweenClosed(-2, 0, -2, 16, 10, 16))
                        if (!scene.getLevel().getBlockState(p).isAir())
                            blocks++;
                    String verdict = blocks < 10 ? "EMPTY" : "ok";
                    try {
                        for (int t = 0; t < 6000 && !scene.isFinished(); t++)
                            scene.tick(mc, false);
                        if (!scene.isFinished())
                            verdict = "NEVER ENDS";
                    } catch (Throwable e) {
                        verdict = "THREW " + e;
                    }
                    out.add(scene.getId() + ": " + blocks + " blocks, " + scene.getTotalTime() + " ticks, " + verdict);
                }
                return out;
            });
            total += results.size();
            results.stream().filter(r -> !r.endsWith(", ok")).forEach(r -> problems.add(id + " / " + r));
        }
        log("ponder: " + total + " scenes for " + ids.size() + " items");
        problems.forEach(p -> log("ponder: " + p));
        for (Block block : List.of(CCBlocks.CRANK_WHEEL.get(), CCBlocks.KINETIC_BATTERY.get(), CCBlocks.SIX_WAY_GEARBOX.get())) {
            context.runOnClient(mc -> ScreenOpener.open(PonderUI.of(new ItemStack(block))));
            context.waitTicks(100);
            context.takeScreenshot("ponder-" + BuiltInRegistries.BLOCK.getKey(block).getPath());
            context.runOnClient(mc -> ScreenOpener.open(null));
            context.waitTicks(5);
        }
        expect(problems.isEmpty(), problems.size() + " ponder scene(s) broken, first: " + (problems.isEmpty() ? "" : problems.getFirst()));
    }

    /** Every Connected block with a block entity, default state, two blocks apart. */
    private void placeGallery(TestServerContext server) throws Exception {
        List<String> notes = server.computeOnServer(s -> {
            ServerLevel level = s.overworld();
            List<String> problems = new ArrayList<>();
            int i = 0;
            for (Block block : BuiltInRegistries.BLOCK) {
                Identifier id = BuiltInRegistries.BLOCK.getKey(block);
                if (!id.getNamespace().equals("create_connected") || !(block instanceof EntityBlock))
                    continue;
                BlockPos pos = new BlockPos((i % GALLERY_COLUMNS) * 2, FLOOR + 1, GALLERY_Z + (i / GALLERY_COLUMNS) * 2);
                i++;
                try {
                    level.setBlockAndUpdate(pos, block.defaultBlockState());
                } catch (RuntimeException e) {
                    problems.add(id + ": " + e);
                }
            }
            problems.addFirst(i + " blocks with a block entity");
            return problems;
        });
        notes.forEach(n -> log("gallery: " + n));
        expect(notes.size() == 1, "some gallery blocks threw while being placed");
    }

    private void drawWith(ClientGameTestContext context, TestSingleplayerContext singleplayer, TestServerContext server, String backend) {
        setBackend(context, backend);
        context.waitTicks(20);
        String current = context.computeOnClient(mc -> String.valueOf(BackendManager.currentBackend()));
        boolean on = context.computeOnClient(mc -> BackendManager.isBackendOn());
        log("backend asked " + backend + ", in use " + current + " (visuals " + (on ? "on" : "off") + ")");
        if (backend.equals(OFF_BACKEND))
            expect(!on, "Flywheel did not switch off, so the renderers were not exercised");
        String tag = on ? "flywheel" : "renderers";

        look(server, 3.5, FLOOR + 4.2, COGWHEEL_Z - 3.6, 3.5, FLOOR + 2.5, COGWHEEL_Z + 0.5);
        singleplayer.getConnection().waitForChunksRender();
        context.waitTicks(30);
        context.takeScreenshot("chain-cogwheels-" + tag);

        look(server, 3.5, FLOOR + 3.0, COGWHEEL_Z + 2.6, 3.5, FLOOR + 2.3, COGWHEEL_Z + 0.5);
        context.waitTicks(30);
        context.takeScreenshot("chain-cogwheels-back-" + tag);

        look(server, ROW_X + 1.5, FLOOR + 4.0, ROW_Z - 2.2, ROW_X + 1.5, FLOOR + 1.6, ROW_Z + 0.5);
        context.waitTicks(30);
        context.takeScreenshot("chain-cogwheel-row-" + tag);

        look(server, GALLERY_COLUMNS - 1, FLOOR + 11, GALLERY_Z - 6, GALLERY_COLUMNS - 1, FLOOR + 1, GALLERY_Z + 8);
        singleplayer.getConnection().waitForChunksRender();
        context.waitTicks(30);
        context.takeScreenshot("gallery-" + tag);
    }

    /** What {@code /flywheel backend <id>} does: change the config, then rebuild the level renderer. */
    private static void setBackend(ClientGameTestContext context, String backend) {
        context.runOnClient(mc -> {
            FabricFlwConfig.INSTANCE.client.backend.set(backend);
            mc.levelExtractor.allChanged();
        });
    }

    private void checkGameLog() throws Exception {
        Path gameLog = FabricLoader.getInstance().getGameDir().resolve("logs").resolve("latest.log");
        if (!Files.exists(gameLog)) {
            log("no game log to check at " + gameLog);
            return;
        }
        int bad = 0;
        for (String line : new String(Files.readAllBytes(gameLog), StandardCharsets.UTF_8).split("\\R")) {
            boolean ours = line.contains("create_connected") || line.contains("hlysine");
            // NoSuchFileException is the first read of a config file that does not exist yet: harmless.
            boolean error = (line.contains("Exception") && !line.contains("NoSuchFileException"))
                    || line.contains("/ERROR]") || line.contains("Mixin apply failed")
                    // A pink cube, logged only as a warning: a new vanilla wood adds a linked button without assets.
                    || line.contains("Missing model for variant") || line.contains("Missing block model") || line.contains("Missing item model");
            if (ours && error && ++bad <= 8)
                log("game log: " + line.strip());
        }
        expect(bad == 0, bad + " error line(s) naming Connected in the game log (see the [CC-TEST] game log lines above)");
    }

    private static void look(TestServerContext server, double ex, double ey, double ez, double tx, double ty, double tz) {
        double dx = tx - ex, dy = ty - ey, dz = tz - ez;
        float yaw = (float) Math.toDegrees(Math.atan2(-dx, dz));
        float pitch = (float) -Math.toDegrees(Math.atan2(dy, Math.sqrt(dx * dx + dz * dz)));
        server.runCommand(String.format(Locale.ROOT, "tp @p %.3f %.3f %.3f %.4f %.4f", ex, ey - EYE, ez, yaw, pitch));
    }

    private void step(String name, Step step) {
        try {
            step.run();
            log(name + ": done");
        } catch (Throwable t) {
            String message = name + ": " + t;
            log("FAIL: " + message);
            t.printStackTrace(System.out);
            failures.add(message);
        }
    }

    private void expect(boolean ok, String message) {
        if (!ok) {
            log("FAIL: " + message);
            failures.add(message);
        }
    }

    private static void log(String message) {
        System.out.println("[CC-TEST] " + message);
    }
}
