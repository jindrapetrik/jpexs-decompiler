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
package com.jpexs.decompiler.flash.action.model;

import com.jpexs.decompiler.flash.IdentifiersDeobfuscation;
import com.jpexs.decompiler.flash.SourceGeneratorLocalData;
import com.jpexs.decompiler.flash.action.parser.script.ActionSourceGenerator;
import com.jpexs.decompiler.flash.action.swf4.ActionPush;
import com.jpexs.decompiler.flash.action.swf5.ActionCallMethod;
import com.jpexs.decompiler.flash.action.swf5.ActionNewMethod;
import com.jpexs.decompiler.flash.ecma.Undefined;
import com.jpexs.decompiler.flash.helpers.GraphTextWriter;
import com.jpexs.decompiler.graph.CompilationException;
import com.jpexs.decompiler.graph.GraphSourceItem;
import com.jpexs.decompiler.graph.GraphSourceItemPos;
import com.jpexs.decompiler.graph.GraphTargetItem;
import com.jpexs.decompiler.graph.GraphTargetVisitorInterface;
import com.jpexs.decompiler.graph.SourceGenerator;
import com.jpexs.decompiler.graph.model.LocalData;
import java.util.List;
import java.util.Objects;

/**
 * New method.
 *
 * @author JPEXS
 */
public class NewMethodActionItem extends ActionItem {

    /**
     * Method name
     */
    public GraphTargetItem methodName;

    /**
     * Script object
     */
    public GraphTargetItem scriptObject;

    /**
     * Arguments
     */
    public List<GraphTargetItem> arguments;
    
    /**
     * Is getter
     */
    public boolean isGetter;

    @Override
    public void visit(GraphTargetVisitorInterface visitor) {
        visitor.visit(scriptObject);
        visitor.visitAll(arguments);
        visitor.visit(methodName);
    }

    /**
     * Constructor.
     *
     * @param instruction Instruction
     * @param lineStartIns Line start instruction
     * @param scriptObject Script object
     * @param methodName Method name
     * @param arguments Arguments
     */
    public NewMethodActionItem(GraphSourceItem instruction, GraphSourceItem lineStartIns, GraphTargetItem scriptObject, GraphTargetItem methodName, List<GraphTargetItem> arguments) {
        super(instruction, lineStartIns, PRECEDENCE_PRIMARY);
        this.methodName = methodName;
        this.arguments = arguments;
        this.scriptObject = scriptObject;
    }

    /**
     * Checks whether the receiver is a call or a member of a call result.
     *
     * @return True if the receiver needs parentheses after new
     */
    private boolean isCallReceiver() {
        GraphTargetItem object = scriptObject;
        while (object instanceof GetMemberActionItem) {
            object = ((GetMemberActionItem) object).object;
        }
        return object instanceof CallFunctionActionItem || object instanceof CallMethodActionItem;
    }

    @Override
    public GraphTextWriter appendTo(GraphTextWriter writer, LocalData localData) throws InterruptedException {
        boolean blankMethod = false;
        if (methodName instanceof DirectValueActionItem) {
            if (((DirectValueActionItem) methodName).value == Undefined.INSTANCE) {
                blankMethod = true;
            } else if (((DirectValueActionItem) methodName).value instanceof String) {
                if (((DirectValueActionItem) methodName).value.equals("")) {
                    blankMethod = true;
                }
            }
        }
        writer.append("new ");
        if (As2ClassMemberScope.canShorten(scriptObject, methodName, localData)) {
            methodName.toStringNoQuotes(writer, localData);
        } else {
            // Without parentheses, new f().W() parses as (new f()).W().
            boolean parentheses = isCallReceiver();
            if (parentheses) {
                writer.append("(");
            }
            appendMemberObject(scriptObject, localData, writer);
            if (parentheses) {
                writer.append(")");
            }
            if (!blankMethod) {
                if (methodName instanceof DirectValueActionItem) {
                    if (((DirectValueActionItem) methodName).value == Undefined.INSTANCE) {
                        //empty
                    } else if ((((DirectValueActionItem) methodName).value instanceof String)
                            && (IdentifiersDeobfuscation.isValidName(false, (String) ((DirectValueActionItem) methodName).value))) {
                        writer.append(".");
                        ((DirectValueActionItem) methodName).toStringNoQuotes(writer, localData);
                    } else {
                        writer.append("[");
                        methodName.toString(writer, localData);
                        writer.append("]");
                    }
                } else {
                    writer.append("[");
                    methodName.toString(writer, localData);
                    writer.append("]");
                }
            }
        }
        writer.spaceBeforeCallParenthesis(arguments.size());
        writer.append("(");
        for (int t = 0; t < arguments.size(); t++) {
            if (t > 0) {
                writer.append(",");
            }
            arguments.get(t).toString(writer, localData);
        }
        return writer.append(")");
    }

    @Override
    public List<GraphSourceItemPos> getNeededSources() {
        List<GraphSourceItemPos> ret = super.getNeededSources();
        ret.addAll(methodName.getNeededSources());
        ret.addAll(scriptObject.getNeededSources());
        for (GraphTargetItem ti : arguments) {
            ret.addAll(ti.getNeededSources());
        }
        return ret;
    }

    @Override
    public List<GraphSourceItem> toSource(SourceGeneratorLocalData localData, SourceGenerator generator) throws CompilationException {
        if (isGetter) {
            ActionSourceGenerator asGenerator = (ActionSourceGenerator) generator;
            String charset = asGenerator.getCharset();

            String methodNameAsStr = ((DirectValueActionItem) methodName).getAsString();

            return toSourceMerge(
                    localData, generator,
                    toSourceCall(localData, generator, arguments),
                    new ActionPush((Long) (long) 0, charset),
                    scriptObject,
                    asGenerator.pushConst("__get__" + methodNameAsStr),
                    new ActionCallMethod(),
                    new ActionPush(Undefined.INSTANCE, charset),
                    new ActionNewMethod()
            );
        }
        
        return toSourceMerge(localData, generator, toSourceCall(localData, generator, arguments), scriptObject, methodName, new ActionNewMethod());
    }

    @Override
    public boolean hasReturnValue() {
        return true;
    }

    @Override
    public int hashCode() {
        int hash = 7;
        hash = 47 * hash + Objects.hashCode(this.methodName);
        hash = 47 * hash + Objects.hashCode(this.scriptObject);
        hash = 47 * hash + Objects.hashCode(this.arguments);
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
        final NewMethodActionItem other = (NewMethodActionItem) obj;
        if (!Objects.equals(this.methodName, other.methodName)) {
            return false;
        }
        if (!Objects.equals(this.scriptObject, other.scriptObject)) {
            return false;
        }
        if (!Objects.equals(this.arguments, other.arguments)) {
            return false;
        }
        return true;
    }

    @Override
    public boolean valueEquals(GraphTargetItem obj) {
        if (this == obj) {
            return true;
        }
        if (obj == null) {
            return false;
        }
        if (getClass() != obj.getClass()) {
            return false;
        }
        final NewMethodActionItem other = (NewMethodActionItem) obj;
        if (!GraphTargetItem.objectsValueEquals(this.methodName, other.methodName)) {
            return false;
        }
        if (!GraphTargetItem.objectsValueEquals(this.scriptObject, other.scriptObject)) {
            return false;
        }
        if (!GraphTargetItem.objectsValueEquals(this.arguments, other.arguments)) {
            return false;
        }
        return true;
    }

    @Override
    public boolean hasSideEffect() {
        return true;
    }

}
