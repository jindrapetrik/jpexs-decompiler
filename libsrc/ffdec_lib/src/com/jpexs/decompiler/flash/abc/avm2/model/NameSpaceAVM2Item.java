/*
 *  Copyright (C) 2010-2026 JPEXS, All rights reserved.
 * 
 * This library is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Lesser General Public
 * License as published by the Free Software Foundation; either
 * version 3.0 of the License, or (at your option) any later version.
 * 
 * This library is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the GNU
 * Lesser General Public License for more details.
 * 
 * You should have received a copy of the GNU Lesser General Public
 * License along with this library.
 */
package com.jpexs.decompiler.flash.abc.avm2.model;

import com.jpexs.decompiler.flash.IdentifiersDeobfuscation;
import com.jpexs.decompiler.flash.SourceGeneratorLocalData;
import com.jpexs.decompiler.flash.abc.avm2.AVM2ConstantPool;
import com.jpexs.decompiler.flash.abc.avm2.instructions.AVM2Instructions;
import com.jpexs.decompiler.flash.abc.types.Namespace;
import com.jpexs.decompiler.flash.helpers.GraphTextWriter;
import com.jpexs.decompiler.graph.CompilationException;
import com.jpexs.decompiler.graph.DottedChain;
import com.jpexs.decompiler.graph.GraphSourceItem;
import com.jpexs.decompiler.graph.GraphTargetItem;
import com.jpexs.decompiler.graph.SourceGenerator;
import com.jpexs.decompiler.graph.TypeItem;
import com.jpexs.decompiler.graph.model.LocalData;
import java.util.List;

/**
 * Namespace.
 *
 * @author JPEXS
 */
public class NameSpaceAVM2Item extends AVM2Item {

    /**
     * Namespace index
     */
    public int namespaceIndex;

    /**
     * Constructor.
     * @param instruction Instruction
     * @param lineStartIns Line start instruction
     * @param namespaceIndex Namespace index
     */
    public NameSpaceAVM2Item(GraphSourceItem instruction, GraphSourceItem lineStartIns, int namespaceIndex) {
        super(instruction, lineStartIns, NOPRECEDENCE);
        this.namespaceIndex = namespaceIndex;
    }

    @Override
    public GraphTextWriter appendTo(GraphTextWriter writer, LocalData localData) {
        if (namespaceIndex == 0) {
            return writer.append("*"); //?
        }
        AVM2ConstantPool constants = localData.constantsAvm2;

        DottedChain dc = writer.getNamespaceAlias(namespaceIndex);
        if (dc == null) {
            dc = localData.abc.findCustomNsOfNamespace(namespaceIndex, localData.scriptIndex);
        }
        Namespace namespace = constants.getNamespace(namespaceIndex);
        if ((dc == null || dc.isEmpty()) && namespace.kind == Namespace.KIND_NAMESPACE) {
            dc = writer.getGeneratedNamespace(namespace.getRawName(constants));
        }
        String nsname = dc != null ? dc.getLast() : null;

        if (nsname != null) {
            String identifier = IdentifiersDeobfuscation.printIdentifier(localData.abc.getSwf(), localData.usedDeobfuscations, true, nsname);
            if (identifier != null && !identifier.isEmpty()) {
                writer.append(identifier);
                return writer;
            }
        }

        writer.append("§§namespace(").append(namespaceIndex).append(")");
        return writer;
    }

    @Override
    public GraphTargetItem returnType() {
        return new TypeItem("Namespace");
    }

    @Override
    public boolean hasReturnValue() {
        return true;
    }

    @Override
    public int hashCode() {
        int hash = 3;
        hash = 31 * hash + this.namespaceIndex;
        return hash;
    }

    @Override
    public boolean equals(Object obj) {
        if (this == obj) {
            return true;
        }
        if (obj == null) {
            return false;
        }
        if (getClass() != obj.getClass()) {
            return false;
        }
        final NameSpaceAVM2Item other = (NameSpaceAVM2Item) obj;
        if (this.namespaceIndex != other.namespaceIndex) {
            return false;
        }
        return true;
    }

    @Override
    public List<GraphSourceItem> toSource(SourceGeneratorLocalData localData, SourceGenerator generator) throws CompilationException {
        return toSourceMerge(localData, generator, ins(AVM2Instructions.PushNamespace, namespaceIndex));
    }
}
