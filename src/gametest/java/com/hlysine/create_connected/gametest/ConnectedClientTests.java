package com.hlysine.create_connected.gametest;

import com.hlysine.create_connected.registries.CCBlockEntityTypes;
import com.hlysine.create_connected.registries.CCBlocks;
import com.hlysine.create_connected.registries.CCSequencerInstructions;
import com.zurrtum.create.AllBlocks;
import com.zurrtum.create.client.catnip.gui.ScreenOpener;
import com.zurrtum.create.client.content.kinetics.transmission.sequencer.SequencedGearshiftScreen;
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
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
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
            server.runCommand("gamemode spectator @p");
            server.runCommand("difficulty peaceful");
            server.runCommand("time set noon");
            server.runCommand("weather clear");
            server.runCommand("fill -4 " + (FLOOR + 1) + " -6 28 " + (FLOOR + 12) + " 26 air");
            server.runCommand("fill -4 " + FLOOR + " -6 28 " + FLOOR + " 26 stone");

            step("place the chain cogwheels", () -> placeCogwheels(server));
            step("place the gallery", () -> placeGallery(server));
            context.waitTicks(40);

            step("sequenced gearshift screen with Connected's instructions", () -> openGearshiftScreen(context, server));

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
        singleplayer.getClientLevel().waitForChunksRender();
        context.waitTicks(30);
        context.takeScreenshot("chain-cogwheels-" + tag);

        look(server, 3.5, FLOOR + 3.0, COGWHEEL_Z + 2.6, 3.5, FLOOR + 2.3, COGWHEEL_Z + 0.5);
        context.waitTicks(30);
        context.takeScreenshot("chain-cogwheels-back-" + tag);

        look(server, GALLERY_COLUMNS - 1, FLOOR + 11, GALLERY_Z - 6, GALLERY_COLUMNS - 1, FLOOR + 1, GALLERY_Z + 8);
        singleplayer.getClientLevel().waitForChunksRender();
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
                    || line.contains("/ERROR]") || line.contains("Mixin apply failed");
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
