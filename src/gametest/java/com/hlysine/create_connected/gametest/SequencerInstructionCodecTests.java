package com.hlysine.create_connected.gametest;

import com.hlysine.create_connected.registries.CCSequencerInstructions;
import com.mojang.serialization.DataResult;
import com.zurrtum.create.content.kinetics.transmission.sequencer.Instruction;
import com.zurrtum.create.content.kinetics.transmission.sequencer.SequencerInstructions;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;

/**
 * The Sequenced Gearshift instructions Connected adds (turn until, turn for a time, loop) are
 * appended to Create Fly's enum by a mixin. Instructions are saved through
 * {@code SequencerInstructions.CODEC}, which Create Fly builds from the enum's values when the class
 * loads -- before the mixin appends anything -- so it has to be rebuilt afterwards, or a saved
 * gearshift using them cannot be read back.
 */
public class SequencerInstructionCodecTests {
    @GameTest(maxTicks = 5)
    public void connectedInstructionsSurviveSaving(GameTestHelper helper) {
        for (SequencerInstructions type : new SequencerInstructions[] {
                CCSequencerInstructions.TURN_AWAIT, CCSequencerInstructions.TURN_TIME, CCSequencerInstructions.LOOP }) {
            Instruction instruction = new Instruction(type, 7);
            DataResult<Tag> saved = Instruction.CODEC.encodeStart(NbtOps.INSTANCE, instruction);
            Tag tag = saved.resultOrPartial().orElse(null);
            if (tag == null)
                throw helper.assertionException("%s could not be saved: %s".formatted(type, saved));
            DataResult<Instruction> read = Instruction.CODEC.parse(NbtOps.INSTANCE, tag);
            Instruction back = read.result().orElse(null);
            if (back == null)
                throw helper.assertionException("%s was saved as %s and could not be read back: %s".formatted(type, tag, read));
            if (back.instruction != type)
                throw helper.assertionException("%s came back as %s".formatted(type, back.instruction));
        }
        helper.succeed();
    }
}
