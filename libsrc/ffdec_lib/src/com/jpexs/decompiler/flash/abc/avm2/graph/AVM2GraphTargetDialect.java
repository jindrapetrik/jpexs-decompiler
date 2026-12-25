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
package com.jpexs.decompiler.flash.abc.avm2.graph;

import com.jpexs.decompiler.flash.abc.avm2.model.CoerceAVM2Item;
import com.jpexs.decompiler.flash.abc.avm2.model.ConvertAVM2Item;
import com.jpexs.decompiler.flash.abc.avm2.model.DoubleValueAVM2Item;
import com.jpexs.decompiler.flash.abc.avm2.model.IntegerValueAVM2Item;
import com.jpexs.decompiler.flash.abc.avm2.model.LocalRegAVM2Item;
import com.jpexs.decompiler.flash.abc.avm2.model.NameValuePair;
import com.jpexs.decompiler.flash.abc.avm2.model.NewArrayAVM2Item;
import com.jpexs.decompiler.flash.abc.avm2.model.NewObjectAVM2Item;
import com.jpexs.decompiler.flash.abc.avm2.model.NullAVM2Item;
import com.jpexs.decompiler.flash.abc.avm2.model.PostDecrementAVM2Item;
import com.jpexs.decompiler.flash.abc.avm2.model.PostIncrementAVM2Item;
import com.jpexs.decompiler.flash.abc.avm2.model.SetLocalAVM2Item;
import com.jpexs.decompiler.flash.abc.avm2.model.StringAVM2Item;
import com.jpexs.decompiler.flash.abc.avm2.model.UndefinedAVM2Item;
import com.jpexs.decompiler.flash.abc.avm2.model.clauses.DeclarationAVM2Item;
import com.jpexs.decompiler.flash.abc.avm2.model.operations.PreDecrementAVM2Item;
import com.jpexs.decompiler.flash.abc.avm2.model.operations.PreIncrementAVM2Item;
import com.jpexs.decompiler.flash.ecma.ArrayType;
import com.jpexs.decompiler.flash.ecma.Null;
import com.jpexs.decompiler.flash.ecma.ObjectType;
import com.jpexs.decompiler.flash.ecma.Undefined;
import com.jpexs.decompiler.flash.helpers.GraphTextWriter;
import com.jpexs.decompiler.graph.GraphTargetDialect;
import com.jpexs.decompiler.graph.GraphTargetItem;
import com.jpexs.decompiler.graph.model.FalseItem;
import com.jpexs.decompiler.graph.model.LocalData;
import com.jpexs.decompiler.graph.model.TrueItem;
import java.util.ArrayList;
import java.util.List;

/**
 * AVM2 dialect.
 *
 * @author JPEXS
 */
public class AVM2GraphTargetDialect extends GraphTargetDialect {

    public static final GraphTargetDialect INSTANCE = new AVM2GraphTargetDialect();

    private AVM2GraphTargetDialect() {

    }

    @Override
    public String getName() {
        return "AVM2";
    }

    @Override
    public GraphTargetItem valToItem(Object r) {
        if (r == null) {
            return null;
        }
        if (r instanceof Boolean) {
            if ((Boolean) r) {
                return new TrueItem(this, null, null);
            } else {
                return new FalseItem(this, null, null);
            }
        }
        if (r instanceof String) {
            return new StringAVM2Item(null, null, (String) r);
        }
        if (r instanceof Long) {
            return new DoubleValueAVM2Item(null, null, (double) (Long) r);
        }
        if (r instanceof Integer) {
            return new IntegerValueAVM2Item(null, null, (Integer) r);
        }

        if (r instanceof Double) {
            return new DoubleValueAVM2Item(null, null, (Double) r);
        }
        if (r instanceof Null) {
            return new NullAVM2Item(null, null);
        }
        if (r instanceof Undefined) {
            return new UndefinedAVM2Item(null, null);
        }
        if (r instanceof ArrayType) {
            List<GraphTargetItem> vals = new ArrayList<>();
            ArrayType at = (ArrayType) r;
            for (Object v : at.values) {
                vals.add(valToItem(v));
            }
            return new NewArrayAVM2Item(null, null, vals);
        }
        if (r instanceof ObjectType) {
            List<NameValuePair> props = new ArrayList<>();
            ObjectType ot = (ObjectType) r;
            for (String k : ot.getAttributeNames()) {
                props.add(new NameValuePair(valToItem(k), valToItem(ot.getAttribute(k))));
            }
            return new NewObjectAVM2Item(null, null, props);
        }
        return null;
    }

    @Override
    public boolean doesAllowMultilevelBreaks() {
        return true;
    }

    @Override
    public boolean isForLoopCounter(GraphTargetItem initializer, GraphTargetItem counter, GraphTargetItem update) {
        if (initializer instanceof DeclarationAVM2Item) {
            DeclarationAVM2Item declaration = (DeclarationAVM2Item) initializer;
            if (!declaration.showValue) {
                return false;
            }
            initializer = declaration.assignment;
        }
        if (!(initializer instanceof SetLocalAVM2Item) || !(counter instanceof LocalRegAVM2Item)) {
            return false;
        }
        SetLocalAVM2Item assignment = (SetLocalAVM2Item) initializer;
        if (assignment.hideValue || assignment.compoundOperator != null
                || assignment.regIndex != ((LocalRegAVM2Item) counter).regIndex) {
            return false;
        }
        GraphTargetItem updated;
        if (update instanceof PostIncrementAVM2Item) {
            updated = ((PostIncrementAVM2Item) update).object;
        } else if (update instanceof PostDecrementAVM2Item) {
            updated = ((PostDecrementAVM2Item) update).object;
        } else if (update instanceof PreIncrementAVM2Item || update instanceof PreDecrementAVM2Item) {
            updated = update.value;
        } else if (update instanceof SetLocalAVM2Item) {
            SetLocalAVM2Item compound = (SetLocalAVM2Item) update;
            if (compound.hideValue || (!"+".equals(compound.compoundOperator) && !"-".equals(compound.compoundOperator))) {
                return false;
            }
            updated = compound.getObject();
        } else {
            return false;
        }
        return counter.valueEquals(updated);
    }
    
    @Override
    public GraphTextWriter writeTemporaryDeclaration(GraphTextWriter writer, LocalData localData, String suffix, int tempIndex, GraphTargetItem value) throws InterruptedException {
        writer.append("var ");
        writer.append("_temp");        
        writer.append(suffix);
        writer.append("_").append(tempIndex).append(":*");
        if (value != null) {
            writer.append(" = ");
            value.appendTry(writer, localData);
        }
        return writer;
    }

    @Override
    public GraphTargetItem copyCoerce(GraphTargetItem coercedOriginal, GraphTargetItem newValue) {
        if (coercedOriginal instanceof ConvertAVM2Item) {
            return new ConvertAVM2Item(coercedOriginal.getSrc(), coercedOriginal.getLineStartItem(), newValue, ((ConvertAVM2Item) coercedOriginal).type);
        }
        if (coercedOriginal instanceof CoerceAVM2Item) {
            return new CoerceAVM2Item(coercedOriginal.getSrc(), coercedOriginal.getLineStartItem(), newValue, ((CoerceAVM2Item) coercedOriginal).typeObj);
        }
        return super.copyCoerce(coercedOriginal, newValue);
    }        
}
