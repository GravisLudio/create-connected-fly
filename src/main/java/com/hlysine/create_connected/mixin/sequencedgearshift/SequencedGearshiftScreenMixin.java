package com.hlysine.create_connected.mixin.sequencedgearshift;

import com.hlysine.create_connected.registries.CCSequencerInstructions;
import com.zurrtum.create.client.foundation.gui.AllGuiTextures;
import com.zurrtum.create.content.kinetics.transmission.sequencer.Instruction;
import com.zurrtum.create.client.content.kinetics.transmission.sequencer.SequencedGearshiftScreen;
import com.zurrtum.create.content.kinetics.transmission.sequencer.SequencerInstructions;
import com.zurrtum.create.client.foundation.gui.widget.ScrollInput;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.Vector;

@Mixin(value = SequencedGearshiftScreen.class, remap = false)
public class SequencedGearshiftScreenMixin {
    @Shadow
    private Vector<Instruction> instructions;
    @Shadow
    private Vector<Vector<ScrollInput>> inputs;

    @Inject(
            method = "updateParamsOfRow(I)V",
            at = @At(
                    value = "INVOKE",
                    target = "Lcom/zurrtum/create/client/foundation/gui/widget/ScrollInput;standardStep()Ljava/util/function/Function;",
                    shift = At.Shift.BY,
                    by = 2
            )
    )
    public void updateParamsOfRow(int row, CallbackInfo ci) {
        if (((InstructionAccessor) instructions.get(row)).getInstruction() == CCSequencerInstructions.TURN_TIME) {
            Vector<ScrollInput> rowInputs = inputs.get(row);
            ScrollInput value = rowInputs.get(1);
            value.withStepFunction(context -> {
                int v = context.currentValue;
                if (!context.forward)
                    v--;
                if (v < 20)
                    return context.shift ? 20 : 1;
                return context.shift ? 100 : 20;
            });
        }
    }

    @Inject(
            at = @At(value = "INVOKE", target = "Lcom/zurrtum/create/client/content/kinetics/transmission/sequencer/SequencedGearshiftScreen;updateParamsOfRow(I)V", shift = At.Shift.AFTER),
            method = "instructionUpdated(II)V",
            cancellable = true
    )
    private void handleLoop(int index, int state, CallbackInfo ci) {
        SequencerInstructions newValue = SequencerInstructions.values()[state];
        if (newValue == CCSequencerInstructions.LOOP) {
            for (int i = instructions.size() - 1; i > index; i--) {
                instructions.remove(i);
                Vector<ScrollInput> rowInputs = inputs.get(i);
                ((AbstractSimiScreenAccessor) this).callRemoveWidgets(rowInputs);
                rowInputs.clear();
            }
            ci.cancel();
        }
    }

    @Inject(method = "hasValueParameter(Lcom/zurrtum/create/content/kinetics/transmission/sequencer/SequencerInstructions;)Z", at = @At("HEAD"), cancellable = true)
    private static void create_connected$hasValueParameter(SequencerInstructions def, CallbackInfoReturnable<Boolean> cir) {
        if (def == CCSequencerInstructions.TURN_TIME) {
            cir.setReturnValue(true);
        } else if (def == CCSequencerInstructions.TURN_AWAIT || def == CCSequencerInstructions.LOOP) {
            cir.setReturnValue(false);
        }
    }

    @Inject(method = "hasSpeedParameter(Lcom/zurrtum/create/content/kinetics/transmission/sequencer/SequencerInstructions;)Z", at = @At("HEAD"), cancellable = true)
    private static void create_connected$hasSpeedParameter(SequencerInstructions def, CallbackInfoReturnable<Boolean> cir) {
        if (def == CCSequencerInstructions.TURN_AWAIT || def == CCSequencerInstructions.TURN_TIME) {
            cir.setReturnValue(true);
        } else if (def == CCSequencerInstructions.LOOP) {
            cir.setReturnValue(false);
        }
    }

    @Inject(method = "maxValue(Lcom/zurrtum/create/content/kinetics/transmission/sequencer/SequencerInstructions;)I", at = @At("HEAD"), cancellable = true)
    private static void create_connected$maxValue(SequencerInstructions def, CallbackInfoReturnable<Integer> cir) {
        if (def == CCSequencerInstructions.TURN_TIME) {
            cir.setReturnValue(600);
        } else if (def == CCSequencerInstructions.TURN_AWAIT || def == CCSequencerInstructions.LOOP) {
            cir.setReturnValue(-1);
        }
    }

    @Inject(method = "parameterKey(Lcom/zurrtum/create/content/kinetics/transmission/sequencer/SequencerInstructions;)Ljava/lang/String;", at = @At("HEAD"), cancellable = true)
    private static void create_connected$parameterKey(SequencerInstructions def, CallbackInfoReturnable<String> cir) {
        if (def == CCSequencerInstructions.TURN_TIME) {
            cir.setReturnValue("gui.sequenced_gearshift.instruction.turn_time.duration");
        } else if (def == CCSequencerInstructions.TURN_AWAIT || def == CCSequencerInstructions.LOOP) {
            cir.setReturnValue("");
        }
    }

    @Inject(method = "background(Lcom/zurrtum/create/content/kinetics/transmission/sequencer/SequencerInstructions;)Lcom/zurrtum/create/client/foundation/gui/AllGuiTextures;", at = @At("HEAD"), cancellable = true)
    private static void create_connected$background(SequencerInstructions def, CallbackInfoReturnable<AllGuiTextures> cir) {
        if (def == CCSequencerInstructions.TURN_AWAIT || def == CCSequencerInstructions.TURN_TIME) {
            cir.setReturnValue(AllGuiTextures.SEQUENCER_INSTRUCTION);
        } else if (def == CCSequencerInstructions.LOOP) {
            cir.setReturnValue(AllGuiTextures.SEQUENCER_END);
        }
    }

    @Inject(method = "shiftStep(Lcom/zurrtum/create/content/kinetics/transmission/sequencer/SequencerInstructions;)I", at = @At("HEAD"), cancellable = true)
    private static void create_connected$shiftStep(SequencerInstructions def, CallbackInfoReturnable<Integer> cir) {
        if (def == CCSequencerInstructions.TURN_TIME) {
            cir.setReturnValue(20);
        } else if (def == CCSequencerInstructions.TURN_AWAIT || def == CCSequencerInstructions.LOOP) {
            cir.setReturnValue(-1);
        }
    }

    @Inject(method = "defaultValue(Lcom/zurrtum/create/content/kinetics/transmission/sequencer/SequencerInstructions;)I", at = @At("HEAD"), cancellable = true)
    private static void create_connected$defaultValue(SequencerInstructions def, CallbackInfoReturnable<Integer> cir) {
        if (def == CCSequencerInstructions.TURN_TIME) {
            cir.setReturnValue(10);
        } else if (def == CCSequencerInstructions.TURN_AWAIT || def == CCSequencerInstructions.LOOP) {
            cir.setReturnValue(-1);
        }
    }

    @Inject(method = "formatValue(Lcom/zurrtum/create/content/kinetics/transmission/sequencer/SequencerInstructions;I)Ljava/lang/String;", at = @At("HEAD"), cancellable = true)
    private static void create_connected$formatValue(SequencerInstructions def, int value, CallbackInfoReturnable<String> cir) {
        if (def == CCSequencerInstructions.TURN_TIME) {
            if (value >= 20) {
                cir.setReturnValue((value / 20) + "s");
                return;
            }
            cir.setReturnValue(value + "t");
        }
    }
}
