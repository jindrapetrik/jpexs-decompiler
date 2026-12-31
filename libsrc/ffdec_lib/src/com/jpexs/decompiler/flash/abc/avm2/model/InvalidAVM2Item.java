/*
 * Copyright (C) 2026 JPEXS, All rights reserved.
 *
 * This library is free software; you can redistribute it and/or modify it
 * under the terms of the GNU Lesser General Public License, version 3 or later.
 */
package com.jpexs.decompiler.flash.abc.avm2.model;

import com.jpexs.decompiler.flash.helpers.GraphTextWriter;
import com.jpexs.decompiler.graph.GraphSourceItem;
import com.jpexs.decompiler.graph.GraphTargetItem;
import com.jpexs.decompiler.graph.TypeItem;
import com.jpexs.decompiler.graph.model.ExitItem;
import com.jpexs.decompiler.graph.model.LocalData;

/** Marks the point where malformed bytecode prevents further translation. */
public class InvalidAVM2Item extends AVM2Item implements ExitItem {

    private final String reason;

    public InvalidAVM2Item(GraphSourceItem instruction, GraphSourceItem lineStartInstruction, String reason) {
        super(instruction, lineStartInstruction, NOPRECEDENCE);
        this.reason = reason;
    }

    @Override
    public GraphTextWriter appendTo(GraphTextWriter writer, LocalData localData) throws InterruptedException {
        writer.append("§§invalid(");
        new StringAVM2Item(getSrc(), getLineStartItem(), reason).appendTo(writer, localData);
        return writer.append(")");
    }

    @Override
    public boolean hasReturnValue() {
        return false;
    }

    @Override
    public GraphTargetItem returnType() {
        return TypeItem.UNBOUNDED;
    }

    @Override
    public boolean hasSideEffect() {
        return true;
    }
}
