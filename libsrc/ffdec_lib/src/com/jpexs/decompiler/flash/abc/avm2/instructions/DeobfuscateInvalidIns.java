/*
 * Copyright (C) 2026 JPEXS, All rights reserved.
 *
 * This library is free software; you can redistribute it and/or modify it
 * under the terms of the GNU Lesser General Public License, version 3 or later.
 */
package com.jpexs.decompiler.flash.abc.avm2.instructions;

import com.jpexs.decompiler.flash.abc.AVM2LocalData;
import com.jpexs.decompiler.flash.abc.avm2.model.InvalidAVM2Item;
import com.jpexs.decompiler.graph.GraphTargetItem;
import com.jpexs.decompiler.graph.TranslateStack;
import java.util.List;

/** An invalid instruction retained as a terminal diagnostic during conversion. */
public class DeobfuscateInvalidIns extends InstructionDefinition {

    private final String reason;

    public DeobfuscateInvalidIns(InstructionDefinition original, String reason) {
        super(original.instructionCode, original.instructionName, original.operands, true);
        this.reason = reason;
    }

    @Override
    public boolean isExitInstruction() {
        return true;
    }

    @Override
    public boolean isNotCompileTimeSupported() {
        return true;
    }

    @Override
    public void translate(AVM2LocalData localData, TranslateStack stack, AVM2Instruction ins,
            List<GraphTargetItem> output, String path) {
        stack.finishBlock(output);
        stack.clear();
        output.add(new InvalidAVM2Item(ins, localData.lineStartInstruction, reason));
    }
}
