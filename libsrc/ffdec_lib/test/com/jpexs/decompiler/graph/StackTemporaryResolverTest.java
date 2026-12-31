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
package com.jpexs.decompiler.graph;

import com.jpexs.decompiler.flash.SWF;
import com.jpexs.decompiler.flash.abc.ABC;
import com.jpexs.decompiler.flash.abc.avm2.AVM2Code;
import com.jpexs.decompiler.flash.abc.avm2.graph.AVM2Graph;
import com.jpexs.decompiler.flash.abc.avm2.graph.AVM2GraphTargetDialect;
import com.jpexs.decompiler.flash.abc.avm2.instructions.AVM2Instruction;
import com.jpexs.decompiler.flash.abc.avm2.instructions.AVM2Instructions;
import com.jpexs.decompiler.flash.abc.avm2.model.CallPropertyAVM2Item;
import com.jpexs.decompiler.flash.abc.avm2.model.ConvertAVM2Item;
import com.jpexs.decompiler.flash.abc.avm2.model.FindPropertyAVM2Item;
import com.jpexs.decompiler.flash.abc.avm2.model.FullMultinameAVM2Item;
import com.jpexs.decompiler.flash.abc.avm2.model.GetPropertyAVM2Item;
import com.jpexs.decompiler.flash.abc.avm2.model.InAVM2Item;
import com.jpexs.decompiler.flash.abc.avm2.model.InitPropertyAVM2Item;
import com.jpexs.decompiler.flash.abc.avm2.model.LocalRegAVM2Item;
import com.jpexs.decompiler.flash.abc.avm2.model.ReturnValueAVM2Item;
import com.jpexs.decompiler.flash.abc.avm2.model.SetLocalAVM2Item;
import com.jpexs.decompiler.flash.abc.avm2.model.ThrowAVM2Item;
import com.jpexs.decompiler.flash.abc.avm2.model.clauses.ForEachInAVM2Item;
import com.jpexs.decompiler.flash.abc.avm2.model.clauses.ForInAVM2Item;
import com.jpexs.decompiler.flash.abc.types.ABCException;
import com.jpexs.decompiler.flash.abc.types.InstanceInfo;
import com.jpexs.decompiler.flash.abc.types.MethodBody;
import com.jpexs.decompiler.flash.abc.types.Namespace;
import com.jpexs.decompiler.flash.abc.types.ScriptInfo;
import com.jpexs.decompiler.flash.abc.types.traits.TraitClass;
import com.jpexs.decompiler.flash.abc.types.traits.TraitMethodGetterSetter;
import com.jpexs.decompiler.flash.abc.types.traits.TraitSlotConst;
import com.jpexs.decompiler.flash.abc.types.traits.Traits;
import com.jpexs.decompiler.flash.tags.DoABC2Tag;
import com.jpexs.decompiler.graph.model.IfItem;
import com.jpexs.decompiler.graph.model.BreakItem;
import com.jpexs.decompiler.graph.model.ContinueItem;
import com.jpexs.decompiler.graph.model.DefaultItem;
import com.jpexs.decompiler.graph.model.LoopItem;
import com.jpexs.decompiler.graph.model.PopItem;
import com.jpexs.decompiler.graph.model.PushItem;
import com.jpexs.decompiler.graph.model.SetTemporaryItem;
import com.jpexs.decompiler.graph.model.SwitchItem;
import com.jpexs.decompiler.graph.model.TemporaryItem;
import com.jpexs.decompiler.graph.model.TernarOpItem;
import com.jpexs.decompiler.graph.model.WhileItem;
import com.jpexs.helpers.Reference;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import org.testng.Assert;
import org.testng.annotations.DataProvider;
import org.testng.annotations.Test;

public class StackTemporaryResolverTest {

    private static final GraphTargetDialect DIALECT = AVM2GraphTargetDialect.INSTANCE;

    @DataProvider
    public Object[][] enumerationLoops() {
        return new Object[][]{{false}, {true}};
    }

    private static LoopItem enumerationLoop(boolean each, GraphTargetItem target, GraphTargetItem collection, List<GraphTargetItem> commands) {
        InAVM2Item expression = new InAVM2Item(null, null, target, collection);
        Loop loop = new Loop(1, null, null);
        return each ? new ForEachInAVM2Item(null, null, loop, expression, commands)
                : new ForInAVM2Item(null, null, loop, expression, commands);
    }

    @Test(dataProvider = "enumerationLoops")
    public void testEnumerationWithSwitchDoesNotBlockEarlierStackLoop(boolean each) {
        PopItem counter = new PopItem(DIALECT, null, null);
        PopItem value = new PopItem(DIALECT, null, null);
        WhileItem loop = new WhileItem(DIALECT, null, null, new Loop(0, null, null),
                new ArrayList<>(Collections.singletonList(counter)), new ArrayList<>(Arrays.asList(
                        new SetLocalAVM2Item(null, null, 2, value, TypeItem.UNBOUNDED),
                        new PushItem(DIALECT.valToItem(9)), new PushItem(DIALECT.valToItem(0)))));
        SwitchItem dispatch = new SwitchItem(DIALECT, null, null, new Loop(2, null, null),
                DIALECT.valToItem(0), Arrays.asList(DIALECT.valToItem(0), DIALECT.valToItem(1), new DefaultItem(DIALECT)),
                Arrays.asList(new ArrayList<>(Collections.singletonList(new BreakItem(DIALECT, null, null, 2))),
                        new ArrayList<>(Collections.singletonList(new ContinueItem(DIALECT, null, null, 1))),
                        new ArrayList<>(Collections.singletonList(new BreakItem(DIALECT, null, null, 1)))), Arrays.asList(0, 1, 2));
        LoopItem enumeration = enumerationLoop(each,
                new LocalRegAVM2Item(null, null, 3, null, TypeItem.UNBOUNDED),
                new LocalRegAVM2Item(null, null, 4, null, TypeItem.UNBOUNDED),
                new ArrayList<>(Collections.singletonList(dispatch)));
        List<GraphTargetItem> commands = new ArrayList<>(Arrays.asList(
                new PushItem(DIALECT.valToItem(7)), new PushItem(DIALECT.valToItem(1)),
                loop, new PopItem(DIALECT, null, null), enumeration));

        StackTemporaryResolver.resolve(new Graph(DIALECT, null, Collections.emptyList(), 0), commands, new Reference<>(0), name -> false);

        Assert.assertTrue(commands.get(0) instanceof SetTemporaryItem);
        Assert.assertTrue(commands.get(1) instanceof SetTemporaryItem);
        Assert.assertTrue(counter.resolvedValue instanceof TemporaryItem);
        Assert.assertTrue(value.resolvedValue instanceof TemporaryItem);
        Assert.assertFalse(commands.stream().anyMatch(StackTemporaryResolver::containsUnresolvedPop));
        Assert.assertSame(commands.get(commands.size() - 1), enumeration);
    }

    @Test(dataProvider = "enumerationLoops")
    public void testEnumerationCollectionIsConsumedOnceDespiteContinue(boolean each) {
        GraphTargetItem collection = DIALECT.valToItem("collection");
        PopItem readCollection = new PopItem(DIALECT, null, null);
        LoopItem loop = enumerationLoop(each,
                new LocalRegAVM2Item(null, null, 1, null, TypeItem.UNBOUNDED), readCollection,
                new ArrayList<>(Collections.singletonList(new ContinueItem(DIALECT, null, null, 1))));
        List<GraphTargetItem> commands = new ArrayList<>(Arrays.asList(new PushItem(collection), loop));

        StackTemporaryResolver.resolve(new Graph(DIALECT, null, Collections.emptyList(), 0), commands, new Reference<>(0), name -> false);

        Assert.assertEquals(commands.size(), 1);
        Assert.assertSame(commands.get(0), loop);
        Assert.assertSame(readCollection.resolvedValue, collection);
    }

    @Test(dataProvider = "enumerationLoops")
    public void testEnumerationTargetConsumesStackOnEveryIteration(boolean each) {
        PopItem receiver = new PopItem(DIALECT, null, null);
        GraphTargetItem target = new GetPropertyAVM2Item(null, null, receiver,
                new FullMultinameAVM2Item(true, null, null, 1, "field"), TypeItem.UNBOUNDED, TypeItem.UNBOUNDED, false);
        LoopItem loop = enumerationLoop(each, target, DIALECT.valToItem("collection"), new ArrayList<>());
        PushItem push = new PushItem(DIALECT.valToItem("receiver"));
        List<GraphTargetItem> commands = new ArrayList<>(Arrays.asList(push, loop));

        StackTemporaryResolver.resolve(new Graph(DIALECT, null, Collections.emptyList(), 0), commands, new Reference<>(0), name -> false);

        // A single saved receiver cannot supply arbitrarily many iterations.
        Assert.assertSame(commands.get(0), push);
        Assert.assertNull(receiver.resolvedValue);
    }

    @DataProvider
    public Object[][] propertyLookupPaths() {
        return new Object[][]{{false}, {true}};
    }

    @Test(dataProvider = "propertyLookupPaths")
    public void testSimplePropertyLookupMovesOnlyPastReadOnlyBranch(boolean branchThrows) {
        GraphTargetItem lookup = new FindPropertyAVM2Item(null, null, new FullMultinameAVM2Item(true, null, null, 1, "property"));
        GraphTargetItem condition = new LocalRegAVM2Item(null, null, 1, null, TypeItem.BOOLEAN);
        List<GraphTargetItem> onTrue = new ArrayList<>();
        if (branchThrows) {
            onTrue.add(new ThrowAVM2Item(null, null, DIALECT.valToItem("error")));
        }
        IfItem branch = new IfItem(DIALECT, null, null, condition, onTrue, new ArrayList<>());
        PopItem pop = new PopItem(DIALECT, null, null);
        List<GraphTargetItem> commands = new ArrayList<>(Arrays.asList(
                new PushItem(lookup), branch, new ReturnValueAVM2Item(null, null, pop)));

        StackTemporaryResolver.resolve(new Graph(DIALECT, null, Collections.emptyList(), 0), commands, new Reference<>(0), name -> false);

        if (branchThrows) {
            Assert.assertTrue(commands.get(0) instanceof SetTemporaryItem);
            Assert.assertSame(commands.get(0).value, lookup);
            Assert.assertTrue(pop.resolvedValue instanceof TemporaryItem);
        } else {
            Assert.assertSame(commands.get(0), branch);
            Assert.assertSame(pop.resolvedValue, lookup);
        }
    }

    @DataProvider
    public Object[][] propertyLookupBeforeLocalWrite() {
        return new Object[][]{{false, false, true}, {true, false, false}, {false, true, false}};
    }

    @Test(dataProvider = "propertyLookupBeforeLocalWrite")
    public void testPropertyAssignmentCanInlineNonStrictLookupAcrossLocalWrite(
            boolean strict, boolean hasHandler, boolean inline) {
        int opcode = strict ? AVM2Instructions.FindPropertyStrict : AVM2Instructions.FindProperty;
        FullMultinameAVM2Item name = new FullMultinameAVM2Item(true, null, null, 1, "property");
        GraphTargetItem lookup = new FindPropertyAVM2Item(new AVM2Instruction(0, opcode, new int[]{1}), null, name);
        GraphTargetItem initialValue = new ConvertAVM2Item(null, null, DIALECT.valToItem(0), TypeItem.NUMBER);
        SetLocalAVM2Item store = new SetLocalAVM2Item(null, null, 2, initialValue, TypeItem.NUMBER);
        GraphTargetItem condition = new LocalRegAVM2Item(null, null, 1, null, TypeItem.BOOLEAN);
        GraphTargetItem localValue = new LocalRegAVM2Item(null, null, 2, null, TypeItem.NUMBER);
        GraphTargetItem assigned = new TernarOpItem(DIALECT, null, null, condition, localValue, DIALECT.valToItem(1));
        PopItem receiver = new PopItem(DIALECT, null, null);
        InitPropertyAVM2Item assignment = new InitPropertyAVM2Item(null, null, receiver, name,
                assigned, TypeItem.NUMBER, TypeItem.UNBOUNDED, false);
        List<GraphTargetItem> commands = new ArrayList<>(Arrays.asList(new PushItem(lookup), store, assignment));
        List<GraphException> exceptions = hasHandler ? Collections.singletonList(new GraphException(0, 3, 5))
                : Collections.emptyList();

        StackTemporaryResolver.resolve(new Graph(DIALECT, null, exceptions, 0), commands, new Reference<>(0), nameInUse -> false);

        if (inline) {
            Assert.assertSame(commands.get(0), store);
            Assert.assertSame(receiver.resolvedValue, lookup);
        } else {
            Assert.assertTrue(commands.get(0) instanceof SetTemporaryItem);
            Assert.assertSame(commands.get(0).value, lookup);
            Assert.assertTrue(receiver.resolvedValue instanceof TemporaryItem);
        }
    }

    @DataProvider
    public Object[][] propertyLookupBeforeLoop() {
        return new Object[][]{
            {SlotLocation.OWN, false, MethodLocation.METHOD, true},
            {SlotLocation.OWN, true, MethodLocation.METHOD, false},
            {SlotLocation.MISSING, false, MethodLocation.METHOD, false},
            {SlotLocation.INHERITED, false, MethodLocation.METHOD, true},
            {SlotLocation.INHERITED, true, MethodLocation.METHOD, false},
            {SlotLocation.OTHER_NAMESPACE, false, MethodLocation.METHOD, false},
            {SlotLocation.AMBIGUOUS_BASE, false, MethodLocation.METHOD, false},
            {SlotLocation.OWN, false, MethodLocation.CONSTRUCTOR, true},
            {SlotLocation.OWN, true, MethodLocation.CONSTRUCTOR, false},
            {SlotLocation.INHERITED, false, MethodLocation.CONSTRUCTOR, true},
            {SlotLocation.MISSING, false, MethodLocation.CONSTRUCTOR, false},
            {SlotLocation.OWN, false, MethodLocation.NESTED, false},
            {SlotLocation.INHERITED, false, MethodLocation.NESTED, false}
        };
    }

    private enum SlotLocation {
        OWN, MISSING, INHERITED, OTHER_NAMESPACE, AMBIGUOUS_BASE
    }

    private enum MethodLocation {
        METHOD, CONSTRUCTOR, NESTED
    }

    private static ABC addAbc(SWF swf) {
        DoABC2Tag tag = new DoABC2Tag(swf);
        swf.addTag(tag);
        return tag.getABC();
    }

    private static void addBaseClass(SWF swf, String slotPackage) {
        ABC baseAbc = addAbc(swf);
        InstanceInfo base = new InstanceInfo();
        base.name_index = baseAbc.constants.getQnameId("Base", Namespace.KIND_PACKAGE, "example", true);
        baseAbc.instance_info.add(base);
        TraitSlotConst slot = new TraitSlotConst();
        slot.name_index = baseAbc.constants.getQnameId("field", Namespace.KIND_PACKAGE, slotPackage, true);
        base.instance_traits.traits.add(slot);

        TraitClass baseDefinition = new TraitClass();
        baseDefinition.name_index = base.name_index;
        baseDefinition.class_info = 0;
        ScriptInfo script = new ScriptInfo(new Traits());
        script.traits.traits.add(baseDefinition);
        baseAbc.script_info.add(script);
    }

    @Test(dataProvider = "propertyLookupBeforeLoop")
    public void testOnlyFixedInstanceSlotLookupMovesPastLoop(SlotLocation location, boolean withScope, MethodLocation methodLocation, boolean inline) {
        SWF swf = new SWF();
        ABC abc = addAbc(swf);
        InstanceInfo instance = new InstanceInfo();
        abc.instance_info.add(instance);
        instance.iinit_index = methodLocation == MethodLocation.CONSTRUCTOR ? 0 : 1;
        if (methodLocation == MethodLocation.METHOD) {
            TraitMethodGetterSetter method = new TraitMethodGetterSetter();
            method.method_info = 0;
            instance.instance_traits.traits.add(method);
        }

        int field = abc.constants.getQnameId("field", Namespace.KIND_PACKAGE, "", true);
        if (location == SlotLocation.OWN) {
            TraitSlotConst slot = new TraitSlotConst();
            slot.name_index = field;
            instance.instance_traits.traits.add(slot);
        } else if (location != SlotLocation.MISSING) {
            instance.super_index = abc.constants.getQnameId("Base", Namespace.KIND_PACKAGE, "example", true);
            addBaseClass(swf, location == SlotLocation.OTHER_NAMESPACE ? "different" : "");
            if (location == SlotLocation.AMBIGUOUS_BASE) {
                addBaseClass(swf, "different");
            }
        }

        AVM2Code code = new AVM2Code();
        code.code.add(new AVM2Instruction(0, AVM2Instructions.GetLocal0, null));
        code.code.add(new AVM2Instruction(1, AVM2Instructions.PushScope, null));
        if (withScope) {
            code.code.add(new AVM2Instruction(2, AVM2Instructions.GetLocal1, null));
            code.code.add(new AVM2Instruction(3, AVM2Instructions.PushWith, null));
        }
        MethodBody body = new MethodBody(abc, new Traits(), new byte[0], new ABCException[0]);
        body.method_info = 0;
        body.setCode(code);
        Graph graph = new AVM2Graph(10, null, code, abc, body, false, 0, 0, null, null, null, null, null, null);

        FullMultinameAVM2Item name = new FullMultinameAVM2Item(true, null, null, field, "field");
        GraphTargetItem lookup = new FindPropertyAVM2Item(new AVM2Instruction(0, AVM2Instructions.FindProperty, new int[]{field}), null, name);
        GraphTargetItem object = new LocalRegAVM2Item(null, null, 1, null, TypeItem.UNBOUNDED);
        CallPropertyAVM2Item call = new CallPropertyAVM2Item(null, null, true, object, name, Collections.emptyList(), TypeItem.UNBOUNDED, false);
        GraphTargetItem condition = new LocalRegAVM2Item(null, null, 2, null, TypeItem.BOOLEAN);
        WhileItem loop = new WhileItem(DIALECT, null, null, new Loop(0, null, null),
                Collections.singletonList(condition), new ArrayList<>(Collections.singletonList(call)));
        PopItem receiver = new PopItem(DIALECT, null, null);
        InitPropertyAVM2Item assignment = new InitPropertyAVM2Item(null, null, receiver, name,
                DIALECT.valToItem(1), TypeItem.NUMBER, TypeItem.UNBOUNDED, false);
        List<GraphTargetItem> commands = new ArrayList<>(Arrays.asList(new PushItem(lookup), loop, assignment));

        StackTemporaryResolver.resolve(graph, commands, new Reference<>(0), nameInUse -> false);

        if (inline) {
            Assert.assertSame(commands.get(0), loop);
            Assert.assertSame(receiver.resolvedValue, lookup);
        } else {
            Assert.assertTrue(commands.get(0) instanceof SetTemporaryItem);
            Assert.assertSame(commands.get(0).value, lookup);
            Assert.assertTrue(receiver.resolvedValue instanceof TemporaryItem);
        }
    }

    @Test
    public void testLocalReadAfterAssignmentDoesNotPopAgain() {
        ABC abc = new ABC(null);
        AVM2Code code = new AVM2Code();
        MethodBody body = new MethodBody(abc, new Traits(), new byte[0], new ABCException[0]);
        body.setCode(code);
        Graph graph = new AVM2Graph(10, null, code, abc, body, false, 0, 0, null, null, null, null, null, null);

        GraphTargetItem condition = new LocalRegAVM2Item(null, null, 1, null, TypeItem.BOOLEAN);
        List<GraphTargetItem> onTrue = new ArrayList<>(Collections.singletonList(new PushItem(DIALECT.valToItem(true))));
        List<GraphTargetItem> onFalse = new ArrayList<>(Collections.singletonList(new PushItem(DIALECT.valToItem(false))));
        IfItem branch = new IfItem(DIALECT, null, null, condition, onTrue, onFalse);
        PopItem pop = new PopItem(DIALECT, null, null);
        GraphTargetItem value = new ConvertAVM2Item(null, null, pop, TypeItem.BOOLEAN);
        SetLocalAVM2Item store = new SetLocalAVM2Item(null, null, 2, value, TypeItem.BOOLEAN);
        SetLocalAVM2Item read = new SetLocalAVM2Item(null, null, 2, value, TypeItem.BOOLEAN);
        read.hideValue = true;
        IfItem use = new IfItem(DIALECT, null, null, read, new ArrayList<>(), new ArrayList<>());
        List<GraphTargetItem> commands = new ArrayList<>(Arrays.asList(branch, store, use));

        StackTemporaryResolver.resolve(graph, commands, new Reference<>(0), nameInUse -> false);

        Assert.assertTrue(pop.resolvedValue instanceof TemporaryItem);
        int tempIndex = ((TemporaryItem) pop.resolvedValue).getTempIndex();
        Assert.assertEquals(((SetTemporaryItem) onTrue.get(0)).getTempIndex(), tempIndex);
        Assert.assertEquals(((SetTemporaryItem) onFalse.get(0)).getTempIndex(), tempIndex);
        Assert.assertSame(use.expression, read);
    }

    @DataProvider
    public Object[][] temporaryWrites() {
        return new Object[][]{{2}, {1}};
    }

    @Test(dataProvider = "temporaryWrites")
    public void testSimpleTemporaryReadMovesOnlyPastWritesToOtherTemporaries(int writtenIndex) {
        GraphTargetItem initialValue = DIALECT.valToItem(7);
        SetTemporaryItem initialize = new SetTemporaryItem(DIALECT, null, null, initialValue, 1, "dup", 1);
        TemporaryItem cached = new TemporaryItem(DIALECT, null, null, initialValue, 1);
        SetTemporaryItem write = new SetTemporaryItem(DIALECT, null, null, DIALECT.valToItem(8), writtenIndex, "dup", 1);
        PopItem pop = new PopItem(DIALECT, null, null);
        List<GraphTargetItem> commands = new ArrayList<>(Arrays.asList(
                initialize, new PushItem(cached), write, new ReturnValueAVM2Item(null, null, pop)));

        StackTemporaryResolver.resolve(new Graph(DIALECT, null, Collections.emptyList(), 0), commands, new Reference<>(2), name -> false);

        if (writtenIndex == 1) {
            Assert.assertTrue(commands.get(1) instanceof SetTemporaryItem);
            Assert.assertSame(commands.get(1).value, cached);
            Assert.assertEquals(((TemporaryItem) pop.resolvedValue).getTempIndex(), 3);
        } else {
            Assert.assertSame(commands.get(1), write);
            Assert.assertSame(pop.resolvedValue, cached);
        }
    }
}
