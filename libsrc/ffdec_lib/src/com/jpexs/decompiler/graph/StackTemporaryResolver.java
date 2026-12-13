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
import com.jpexs.decompiler.flash.abc.avm2.model.NullCoalesceAVM2Item;
import com.jpexs.decompiler.flash.abc.avm2.model.SetLocalAVM2Item;
import com.jpexs.decompiler.flash.abc.avm2.model.SetPropertyAVM2Item;
import com.jpexs.decompiler.flash.abc.avm2.model.clauses.ForEachInAVM2Item;
import com.jpexs.decompiler.flash.abc.avm2.model.clauses.ForInAVM2Item;
import com.jpexs.decompiler.flash.action.model.DirectValueActionItem;
import com.jpexs.decompiler.flash.action.model.FunctionActionItem;
import com.jpexs.decompiler.flash.action.model.SetVariableActionItem;
import com.jpexs.decompiler.flash.action.model.StoreRegisterActionItem;
import com.jpexs.decompiler.flash.action.model.TraceActionItem;
import com.jpexs.decompiler.flash.action.model.clauses.ClassActionItem;
import com.jpexs.decompiler.flash.action.model.clauses.WithActionItem;
import com.jpexs.decompiler.flash.action.swf4.RegisterNumber;
import com.jpexs.decompiler.flash.ecma.Undefined;
import com.jpexs.decompiler.graph.model.AndItem;
import com.jpexs.decompiler.graph.model.BinaryOpItem;
import com.jpexs.decompiler.graph.model.BreakItem;
import com.jpexs.decompiler.graph.model.ContinueItem;
import com.jpexs.decompiler.graph.model.DefaultItem;
import com.jpexs.decompiler.graph.model.DoWhileItem;
import com.jpexs.decompiler.graph.model.DuplicateItem;
import com.jpexs.decompiler.graph.model.DuplicateSourceItem;
import com.jpexs.decompiler.graph.model.ExitItem;
import com.jpexs.decompiler.graph.model.ForItem;
import com.jpexs.decompiler.graph.model.GotoItem;
import com.jpexs.decompiler.graph.model.HasTempIndex;
import com.jpexs.decompiler.graph.model.IfItem;
import com.jpexs.decompiler.graph.model.LoopItem;
import com.jpexs.decompiler.graph.model.NotItem;
import com.jpexs.decompiler.graph.model.OrItem;
import com.jpexs.decompiler.graph.model.PopItem;
import com.jpexs.decompiler.graph.model.PushItem;
import com.jpexs.decompiler.graph.model.SetTemporaryItem;
import com.jpexs.decompiler.graph.model.SwitchItem;
import com.jpexs.decompiler.graph.model.TemporaryItem;
import com.jpexs.decompiler.graph.model.TernarOpItem;
import com.jpexs.decompiler.graph.model.TrueItem;
import com.jpexs.decompiler.graph.model.WhileItem;
import com.jpexs.helpers.Reference;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.Predicate;

/**
 * Resolves operand stack values that still cross statements after graph
 * structuring.
 */
public final class StackTemporaryResolver {

    private static final int EMPTY_STACK = -1;

    private static final class Step {
        final GraphTargetItem item;
        final List<GraphTargetItem> commands;
        final int index;
        final int rootIndex;
        final List<Step> next = new ArrayList<>();
        StackValue stack;
        int depth = -1;
        boolean unsupported;
        boolean usedAsValue;
        boolean skipOperands;

        Step(GraphTargetItem item, List<GraphTargetItem> commands, int index, int rootIndex) {
            this.item = item;
            this.commands = commands;
            this.index = index;
            this.rootIndex = rootIndex;
        }

        void link(Step target) {
            if (target != null) {
                next.add(target);
            }
        }
    }

    private static final class StackValue {
        final Step push;
        final StackValue below;
        final int slot;
        StackValue representative = this;
        boolean inlineBlocked;
        PopItem inlineAt;

        StackValue(Step push, StackValue below, int slot) {
            this.push = push;
            this.below = below;
            this.slot = slot;
        }

        StackValue representative() {
            StackValue current = this;
            while (current.representative != current) {
                current.representative = current.representative.representative;
                current = current.representative;
            }
            return current;
        }

        void merge(StackValue other) {
            StackValue first = representative();
            StackValue second = other.representative();
            if (first != second) {
                second.representative = first;
                first.inlineBlocked = true;
            }
        }
    }

    private static final class StackRead {
        final Step step;
        final StackValue source;
        boolean usedAsValue;
        boolean reused;

        StackRead(Step step, StackValue source, boolean usedAsValue) {
            this.step = step;
            this.source = source;
            this.usedAsValue = usedAsValue;
        }

        int slot() {
            return source == null ? EMPTY_STACK : source.slot;
        }
    }

    private final Map<Long, Step> breaks = new HashMap<>();
    private final Map<Long, Step> continues = new HashMap<>();
    private final Map<Step, StackValue> pushes = new IdentityHashMap<>();
    private final Map<PopItem, StackRead> pops = new IdentityHashMap<>();
    private final Set<Step> discards = Collections.newSetFromMap(new IdentityHashMap<>());
    private final Graph graph;

    private StackTemporaryResolver(Graph graph) {
        this.graph = graph;
    }

    static void resolve(Graph graph, List<GraphTargetItem> commands, Reference<Integer> maxTempIndex,
            Predicate<String> nameInUse) {
        if (commands.stream().noneMatch(StackTemporaryResolver::containsUnresolvedPop)) {
            return;
        }
        StackTemporaryResolver resolver = new StackTemporaryResolver(graph);
        Step end = new Step(null, null, -1, -1);
        Step entry = resolver.build(commands, end, -1);
        if (resolver.analyze(entry) && !resolver.pops.isEmpty()) {
            resolver.rewrite(graph.dialect, commands, maxTempIndex, nameInUse);
        }
    }

    private Step build(List<GraphTargetItem> commands, Step next, int rootIndex) {
        return build(commands, next, rootIndex, false);
    }

    private Step build(List<GraphTargetItem> commands, Step next, int rootIndex, boolean lastUsedAsValue) {
        if (commands == null) {
            return next;
        }
        for (int i = commands.size() - 1; i >= 0; i--) {
            GraphTargetItem item = commands.get(i);
            Step step = new Step(item, commands, i, rootIndex < 0 ? i : rootIndex);
            step.usedAsValue = lastUsedAsValue && i == commands.size() - 1;
            int root = step.rootIndex;
            if (item instanceof IfItem) {
                IfItem branch = (IfItem) item;
                step.link(build(branch.onTrue, next, root));
                step.link(build(branch.onFalse, next, root));
            } else if (item instanceof SwitchItem) {
                buildSwitch(step, (SwitchItem) item, next);
            } else if (item instanceof WhileItem || item instanceof DoWhileItem || item instanceof ForItem) {
                step = buildLoop(step, (LoopItem) item, next);
            } else if (item instanceof ForInAVM2Item) {
                ForInAVM2Item loop = (ForInAVM2Item) item;
                step = buildEnumerationLoop(step, loop.expression, loop.commands, next);
            } else if (item instanceof ForEachInAVM2Item) {
                ForEachInAVM2Item loop = (ForEachInAVM2Item) item;
                step = buildEnumerationLoop(step, loop.expression, loop.commands, next);
            } else if (item instanceof BreakItem) {
                long loop = ((BreakItem) item).loopId;
                step.unsupported = !breaks.containsKey(loop);
                step.link(breaks.get(loop));
            } else if (item instanceof ContinueItem) {
                long loop = ((ContinueItem) item).loopId;
                step.unsupported = !continues.containsKey(loop);
                step.link(continues.get(loop));
            } else if (item instanceof GotoItem) {
                GotoItem jump = (GotoItem) item;
                step.unsupported = jump.targetCommands == null || jump.labelName != null;
                step.link(build(jump.targetCommands, next, root));
            } else if (!(item instanceof ExitItem)) {
                if ((item instanceof Block && !(item instanceof ClassActionItem)) || item instanceof WithActionItem) {
                    // A shared stack inside with/try or a transfer out of an
                    // unmodeled block cannot be inferred from its block header.
                    step.unsupported = contains(item, sub -> isStackOperation(sub)
                            || sub instanceof BreakItem || sub instanceof ContinueItem || sub instanceof GotoItem);
                }
                step.link(next);
            }
            next = step;
        }
        return next;
    }

    private void buildSwitch(Step step, SwitchItem item, Step next) {
        breaks.put(item.loop.id, next);
        Step[] cases = new Step[item.caseCommands.size()];
        Step following = next;
        for (int i = cases.length - 1; i >= 0; i--) {
            cases[i] = build(item.caseCommands.get(i), following, step.rootIndex);
            following = cases[i];
        }
        for (int index : item.valuesMapping) {
            if (index < 0 || index >= cases.length) {
                step.unsupported = true;
                break;
            }
            step.link(cases[index]);
        }
        if (item.caseValues.stream().noneMatch(DefaultItem.class::isInstance)) {
            step.link(next);
        }
        // Case labels are evaluated conditionally and in dispatch order.
        step.unsupported |= item.caseValues.stream().anyMatch(value -> contains(value, StackTemporaryResolver::isStackOperation));
        breaks.remove(item.loop.id);
    }

    private Step buildLoop(Step step, LoopItem item, Step next) {
        int root = step.rootIndex;
        breaks.put(item.loop.id, next);
        Step entry;
        if (item instanceof DoWhileItem) {
            DoWhileItem loop = (DoWhileItem) item;
            continues.put(item.loop.id, step);
            entry = build(loop.commands, step, root);
            step.link(entry);
            if (!(loop.expression instanceof TrueItem)) {
                step.link(next);
            }
        } else if (item instanceof ForItem) {
            ForItem loop = (ForItem) item;
            continues.put(item.loop.id, step);
            Step update = build(loop.finalCommands, step, root);
            continues.put(item.loop.id, update);
            step.link(build(loop.commands, update, root));
            if (loop.expression != null && !(loop.expression instanceof TrueItem)) {
                step.link(next);
            }
            entry = build(loop.firstCommands, step, root);
        } else {
            WhileItem loop = (WhileItem) item;
            Step condition = build(loop.expression, step, root, true);
            continues.put(item.loop.id, condition);
            step.link(build(loop.commands, condition, root));
            if (loop.expression.isEmpty() || !(loop.expression.get(loop.expression.size() - 1) instanceof TrueItem)) {
                step.link(next);
            }
            entry = condition;
        }
        breaks.remove(item.loop.id);
        continues.remove(item.loop.id);
        return entry;
    }

    private Step buildEnumerationLoop(Step step, InAVM2Item expression, List<GraphTargetItem> commands, Step next) {
        LoopItem loop = (LoopItem) step.item;
        breaks.put(loop.loop.id, next);
        continues.put(loop.loop.id, step);
        // The collection is evaluated once; only the target and body repeat.
        step.skipOperands = true;
        Step target = new Step(expression.object, step.commands, step.index, step.rootIndex);
        target.usedAsValue = true;
        target.unsupported = expression.object instanceof PushItem;
        target.link(build(commands, step, step.rootIndex));
        step.link(target);
        step.link(next);
        breaks.remove(loop.loop.id);
        continues.remove(loop.loop.id);
        Step collection = new Step(expression.collection, step.commands, step.index, step.rootIndex);
        collection.usedAsValue = true;
        collection.unsupported = expression.collection instanceof PushItem;
        collection.link(step);
        return collection;
    }

    private boolean analyze(Step entry) {
        Deque<Step> pending = new ArrayDeque<>();
        Map<GraphTargetItem, StackValue> pushSources = new IdentityHashMap<>();
        entry.depth = 0;
        pending.add(entry);
        while (!pending.isEmpty()) {
            Step step = pending.remove();
            StackValue stack = step.stack;
            int depth = step.depth;
            GraphTargetItem item = step.item;
            if (step.unsupported) {
                return false;
            }
            List<PopItem> reads = new ArrayList<>();
            if (isUnresolvedPop(item)) {
                reads.add((PopItem) item);
                if (!step.usedAsValue && depth > 0) {
                    discards.add(step);
                }
            } else if (item != null && !step.skipOperands && !(item instanceof WhileItem)) {
                if (!collectPops(item, reads)) {
                    return false;
                }
            }
            reads.sort(Comparator.comparingLong(pop -> pop.order));
            for (PopItem pop : reads) {
                if (depth == 0 && !graph.useUndefinedOnStackUnderflow()) {
                    return false;
                }
                StackRead read = new StackRead(step, stack, !discards.contains(step));
                StackRead previous = pops.putIfAbsent(pop, read);
                if (previous != null) {
                    if (previous.slot() != read.slot()) {
                        return false;
                    }
                    previous.reused = true;
                    previous.usedAsValue |= read.usedAsValue;
                    if (stack != null) {
                        previous.source.merge(stack);
                    }
                }
                if (stack != null) {
                    stack = stack.below;
                    depth--;
                }
            }
            if (item instanceof PushItem) {
                stack = new StackValue(step, stack, depth++);
                StackValue previous = pushSources.putIfAbsent(item, stack);
                if (previous != null) {
                    if (previous.slot != stack.slot) {
                        return false;
                    }
                    previous.merge(stack);
                }
                pushes.put(step, stack);
            }
            for (Step target : step.next) {
                if (target.depth == -1) {
                    target.depth = depth;
                    target.stack = stack;
                    pending.add(target);
                } else if (target.item != null) {
                    if (target.depth != depth) {
                        return false;
                    }
                    // Preserve ambiguity at a join even if the successor has
                    // already been analyzed, for example on a loop back edge.
                    for (StackValue left = target.stack, right = stack; left != right; left = left.below, right = right.below) {
                        left.merge(right);
                    }
                }
            }
        }
        return true;
    }

    private boolean collectPops(GraphTargetItem item, List<PopItem> pops) {
        if (hasConditionalStackOperations(item)) {
            return false;
        }
        Set<GraphTargetItem> seen = Collections.newSetFromMap(new IdentityHashMap<>());
        boolean[] valid = {true};
        visitExpressionChildren(item, new AbstractGraphTargetVisitor() {
            @Override
            public boolean visit(GraphTargetItem child) {
                if (child == null || !seen.add(child)) {
                    return true;
                }
                if (isUnresolvedPop(child)) {
                    pops.add((PopItem) child);
                } else if (child instanceof PushItem || hasConditionalStackOperations(child)) {
                    valid[0] = false;
                } else {
                    visitExpressionChildren(child, this);
                }
                return true;
            }
        });
        return valid[0];
    }

    private void visitExpressionChildren(GraphTargetItem item, GraphTargetVisitorInterface visitor) {
        if (item instanceof DuplicateSourceItem) {
            DuplicateSourceItem source = (DuplicateSourceItem) item;
            if (source.tempIndex > 0 && !source.declaration) {
                return;
            }
        }
        List<GraphTargetItem> printed = graph.getPrintedChildren(item);
        if (printed == null) {
            item.visitNoBlock(visitor);
        } else {
            visitor.visitAll(printed);
        }
    }

    private static boolean isStackOperation(GraphTargetItem item) {
        return item instanceof PushItem || isUnresolvedPop(item);
    }

    private static boolean isUnresolvedPop(GraphTargetItem item) {
        return item instanceof PopItem && ((PopItem) item).resolvedValue == null;
    }

    /**
     * Checks whether the item reads an operand that is still on the stack.
     *
     * @param item Item to check
     * @return True if the item contains an unresolved pop
     */
    public static boolean containsUnresolvedPop(GraphTargetItem item) {
        return contains(item, StackTemporaryResolver::isUnresolvedPop);
    }

    private static boolean hasConditionalStackOperations(GraphTargetItem item) {
        // The left operand and the ternary condition always run.
        if (item instanceof AndItem || item instanceof OrItem || item instanceof NullCoalesceAVM2Item) {
            return contains(((BinaryOpItem) item).rightSide, StackTemporaryResolver::isStackOperation);
        }
        if (item instanceof TernarOpItem) {
            TernarOpItem ternary = (TernarOpItem) item;
            return contains(ternary.onTrue, StackTemporaryResolver::isStackOperation)
                    || contains(ternary.onFalse, StackTemporaryResolver::isStackOperation);
        }
        return false;
    }

    private static boolean contains(GraphTargetItem item, Predicate<GraphTargetItem> match) {
        Set<GraphTargetItem> seen = Collections.newSetFromMap(new IdentityHashMap<>());
        boolean[] found = {false};
        new AbstractGraphTargetVisitor() {
            @Override
            public boolean visit(GraphTargetItem child) {
                if (child != null && !found[0] && seen.add(child)) {
                    found[0] = match.test(child);
                    if (child instanceof FunctionActionItem || child instanceof ClassActionItem) {
                        child.visitNoBlock(this);
                    } else {
                        child.visit(this);
                    }
                }
                return !found[0];
            }
        }.visit(item);
        return found[0];
    }

    private void rewrite(GraphTargetDialect dialect, List<GraphTargetItem> commands, Reference<Integer> maxTempIndex,
            Predicate<String> nameInUse) {
        Set<Integer> readSlots = new HashSet<>();
        pops.forEach((pop, read) -> {
            if (read.source == null) {
                return;
            }
            StackValue source = read.source.representative();
            if (!source.inlineBlocked && !read.reused && read.usedAsValue && source.inlineAt == null
                    && canInlinePush(source.push, read.step, pop)) {
                source.inlineAt = pop;
            } else {
                source.inlineBlocked = true;
                source.inlineAt = null;
            }
        });
        pops.forEach((pop, read) -> {
            if (read.source != null && read.source.inlineAt == null && read.usedAsValue) {
                readSlots.add(read.slot());
            }
        });
        Map<Integer, Step> firstPush = new TreeMap<>();
        pushes.forEach((step, source) -> {
            if (source.inlineAt == null && readSlots.contains(source.slot)) {
                firstPush.merge(source.slot, step, (a, b) -> a.rootIndex <= b.rootIndex ? a : b);
            }
        });
        Map<Integer, Integer> tempIndices = new HashMap<>();
        Map<Integer, List<GraphTargetItem>> declarations = new HashMap<>();
        for (Map.Entry<Integer, Step> entry : firstPush.entrySet()) {
            int index = maxTempIndex.getVal();
            do {
                index++;
            } while (nameInUse.test("_temp_" + index));
            maxTempIndex.setVal(index);
            tempIndices.put(entry.getKey(), index);
            Step first = entry.getValue();
            if (first.commands != commands) {
                SetTemporaryItem declaration = new SetTemporaryItem(dialect, null, null, null, index, "push", 0);
                declaration.declaration = true;
                declarations.computeIfAbsent(first.rootIndex, key -> new ArrayList<>()).add(declaration);
            }
        }
        pops.forEach((pop, read) -> {
            if (read.source == null) {
                pop.resolvedValue = dialect.valToItem(Undefined.INSTANCE);
            } else if (read.source.inlineAt == pop) {
                pop.resolvedValue = read.source.push.item.value;
            } else if (readSlots.contains(read.slot())) {
                pop.resolvedValue = new TemporaryItem(dialect, pop.getSrc(), pop.getLineStartItem(), TypeItem.UNBOUNDED, tempIndices.get(read.slot()));
            }
        });
        Map<List<GraphTargetItem>, Map<Integer, GraphTargetItem>> edits = new IdentityHashMap<>();
        for (Map.Entry<Step, StackValue> entry : pushes.entrySet()) {
            Step step = entry.getKey();
            StackValue source = entry.getValue();
            PushItem push = (PushItem) step.item;
            int slot = source.slot;
            GraphTargetItem replacement = push.value;
            if (source.inlineAt != null) {
                replacement = null;
            } else if (readSlots.contains(slot)) {
                SetTemporaryItem set = new SetTemporaryItem(dialect, push.getSrc(), push.getLineStartItem(), push.value,
                        tempIndices.get(slot), "push", 1);
                set.declaration = step.commands == commands && firstPush.get(slot) == step;
                replacement = set;
            }
            edits.computeIfAbsent(step.commands, key -> new HashMap<>()).put(step.index, replacement);
        }
        for (Step step : discards) {
            edits.computeIfAbsent(step.commands, key -> new HashMap<>()).put(step.index, null);
        }
        edits.putIfAbsent(commands, Collections.emptyMap());
        edits.forEach((list, replacements) -> {
            for (int i = list.size() - 1; i >= 0; i--) {
                if (replacements.containsKey(i)) {
                    GraphTargetItem replacement = replacements.get(i);
                    if (replacement == null) {
                        list.remove(i);
                    } else {
                        list.set(i, replacement);
                    }
                }
                if (list == commands && declarations.containsKey(i)) {
                    list.addAll(i, declarations.get(i));
                }
            }
        });
    }

    private boolean canInlinePush(Step push, Step read, PopItem pop) {
        if (push.commands != read.commands || push.index >= read.index) {
            return false;
        }
        GraphTargetItem value = push.item.value;
        if (!(value instanceof SimpleValue) || !((SimpleValue) value).isSimpleValue()) {
            return false;
        }
        if (isCachedRead(value)) {
            int index = ((HasTempIndex) value).getTempIndex();
            return push.commands.subList(push.index + 1, read.index + 1).stream()
                    .noneMatch(command -> contains(command, item -> writesTemporary(item, index)));
        }
        if (value instanceof HasTempIndex) {
            return false;
        }
        if (isConstantValue(value)) {
            return true;
        }
        if (value.hasSideEffect()) {
            return false;
        }
        int register = avm1RegisterRead(value);
        boolean allowLocalReads = register >= 0 || value instanceof FindPropertyAVM2Item;
        // A static lookup doesn't depend on local registers. If it throws,
        // a handler in this method could observe the reordered writes.
        boolean allowLocalWrites = isNonStrictStaticLookup(value) && graph.getExceptions().isEmpty();
        if (allowLocalWrites && isAssignmentToLookedUpProperty(read.item, pop, (FindPropertyAVM2Item) value)
                && graph.isStablePropertyLookup(value)) {
            return true;
        }
        // A lookup can depend on the scope or run user code. Move it only
        // past commands that reach the use without observable evaluation.
        return hasInertOperands(read.item, pop, allowLocalReads)
                && push.commands.subList(push.index + 1, read.index).stream()
                        .allMatch(command -> canMovePast(command, register, allowLocalReads, allowLocalWrites));
    }

    private static boolean isNonStrictStaticLookup(GraphTargetItem value) {
        if (!(value instanceof FindPropertyAVM2Item)) {
            return false;
        }
        FindPropertyAVM2Item lookup = (FindPropertyAVM2Item) value;
        AVM2Instruction instruction = lookup.getInstruction();
        return instruction != null && instruction.definition.instructionCode == AVM2Instructions.FindProperty
                && lookup.propertyName instanceof FullMultinameAVM2Item
                && !((FullMultinameAVM2Item) lookup.propertyName).isRuntime();
    }

    private static boolean isAssignmentToLookedUpProperty(GraphTargetItem consumer, PopItem pop, FindPropertyAVM2Item lookup) {
        GraphTargetItem name;
        if (consumer instanceof SetPropertyAVM2Item) {
            SetPropertyAVM2Item assignment = (SetPropertyAVM2Item) consumer;
            if (assignment.object != pop || assignment.compoundOperator != null) {
                return false;
            }
            name = assignment.propertyName;
        } else if (consumer instanceof InitPropertyAVM2Item) {
            InitPropertyAVM2Item assignment = (InitPropertyAVM2Item) consumer;
            if (assignment.object != pop || assignment.compoundOperator != null) {
                return false;
            }
            name = assignment.propertyName;
        } else {
            return false;
        }
        return name instanceof FullMultinameAVM2Item && !((FullMultinameAVM2Item) name).isRuntime()
                && ((FullMultinameAVM2Item) name).multinameIndex == ((FullMultinameAVM2Item) lookup.propertyName).multinameIndex;
    }

    private static boolean isConstantValue(GraphTargetItem value) {
        return value instanceof SimpleValue && ((SimpleValue) value).isSimpleValue()
                && !(value instanceof HasTempIndex) && !value.isVariableComputed() && !value.hasSideEffect()
                && (value.isCompileTime() || value instanceof DirectValueActionItem
                && ((DirectValueActionItem) value).value == Undefined.INSTANCE);
    }

    private static boolean isCachedRead(GraphTargetItem item) {
        return (item instanceof TemporaryItem || item instanceof DuplicateItem
                || item instanceof DuplicateSourceItem && !((DuplicateSourceItem) item).declaration)
                && ((HasTempIndex) item).getTempIndex() > 0;
    }

    private static boolean writesTemporary(GraphTargetItem item, int index) {
        return (item instanceof SetTemporaryItem || item instanceof DuplicateSourceItem && ((DuplicateSourceItem) item).declaration)
                && ((HasTempIndex) item).getTempIndex() == index;
    }

    private static int avm1RegisterRead(GraphTargetItem item) {
        if (item instanceof DirectValueActionItem && ((DirectValueActionItem) item).value instanceof RegisterNumber) {
            return ((RegisterNumber) ((DirectValueActionItem) item).value).number;
        }
        return -1;
    }

    private static boolean isInertExpression(GraphTargetItem item, boolean allowLocalReads) {
        if (isConstantValue(item) || allowLocalReads
                && (item instanceof LocalRegAVM2Item || avm1RegisterRead(item) >= 0 || isCachedRead(item))) {
            return true;
        }
        if (item instanceof FullMultinameAVM2Item) {
            FullMultinameAVM2Item multiname = (FullMultinameAVM2Item) item;
            return !multiname.isRuntime();
        }
        if (item instanceof ConvertAVM2Item && isConstantValue(item.value)) {
            GraphTargetItem type = ((ConvertAVM2Item) item).type;
            return TypeItem.NUMBER.equals(type) || TypeItem.INT.equals(type) || TypeItem.UINT.equals(type)
                    || TypeItem.BOOLEAN.equals(type) || TypeItem.STRING.equals(type);
        }
        return item instanceof NotItem && isInertExpression(item.value, allowLocalReads);
    }

    private static boolean canMovePast(GraphTargetItem item, int register, boolean allowLocalReads, boolean allowLocalWrites) {
        if (item instanceof IfItem) {
            IfItem branch = (IfItem) item;
            return isInertExpression(branch.expression, allowLocalReads) && branch.getSubs().stream()
                    .allMatch(commands -> commands.stream().allMatch(command -> canMovePast(command, register, allowLocalReads, allowLocalWrites)));
        }
        if (allowLocalWrites && item instanceof SetLocalAVM2Item) {
            SetLocalAVM2Item store = (SetLocalAVM2Item) item;
            return store.regIndex != 0 && !store.hideValue && store.compoundOperator == null
                    && isInertExpression(store.value, allowLocalReads);
        }
        if (register >= 0 && item instanceof StoreRegisterActionItem) {
            StoreRegisterActionItem store = (StoreRegisterActionItem) item;
            return store.register.number != register && store.compoundOperator == null
                    && isInertExpression(store.value, allowLocalReads);
        }
        if (register >= 0 && item instanceof TraceActionItem) {
            return isConstantValue(item.value);
        }
        return isInertExpression(item instanceof PushItem ? item.value : item, allowLocalReads);
    }

    private boolean hasInertOperands(GraphTargetItem consumer, PopItem pop, boolean allowLocalReads) {
        if (consumer == pop) {
            return true;
        }
        // The receiver is evaluated before the assigned value.
        if (consumer instanceof InitPropertyAVM2Item) {
            InitPropertyAVM2Item assignment = (InitPropertyAVM2Item) consumer;
            return assignment.object == pop && assignment.compoundOperator == null;
        }
        if (consumer instanceof SetPropertyAVM2Item) {
            SetPropertyAVM2Item assignment = (SetPropertyAVM2Item) consumer;
            return assignment.object == pop && assignment.compoundOperator == null;
        }
        if (!(consumer instanceof ExitItem || consumer instanceof IfItem || consumer instanceof TraceActionItem
                || consumer instanceof PushItem || consumer instanceof SetTemporaryItem || consumer instanceof GetPropertyAVM2Item
                || consumer instanceof CallPropertyAVM2Item
                || consumer instanceof SetLocalAVM2Item && !((SetLocalAVM2Item) consumer).hideValue
                && ((SetLocalAVM2Item) consumer).compoundOperator == null
                || consumer instanceof SetVariableActionItem && ((SetVariableActionItem) consumer).compoundOperator == null)) {
            return false;
        }
        return hasReadWithInertSiblings(consumer, pop, allowLocalReads);
    }

    private boolean hasReadWithInertSiblings(GraphTargetItem expression, PopItem pop, boolean allowLocalReads) {
        boolean[] found = {false};
        boolean[] safe = {true};
        visitExpressionChildren(expression, new AbstractGraphTargetVisitor() {
            @Override
            public boolean visit(GraphTargetItem child) {
                if (child == pop || isEagerOperator(child) && hasReadWithInertSiblings(child, pop, allowLocalReads)) {
                    found[0] = true;
                } else if (child != null && !isInertExpression(child, allowLocalReads)) {
                    safe[0] = false;
                }
                return safe[0];
            }
        });
        return found[0] && safe[0];
    }

    private static boolean isEagerOperator(GraphTargetItem item) {
        return item instanceof NotItem || item instanceof BinaryOpItem
                && !(item instanceof AndItem || item instanceof OrItem || item instanceof NullCoalesceAVM2Item);
    }
}
