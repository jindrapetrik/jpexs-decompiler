/*
 *  Copyright (C) 2010-2026 JPEXS
 *
 *  This program is free software: you can redistribute it and/or modify
 *  it under the terms of the GNU General Public License as published by
 *  the Free Software Foundation, either version 3 of the License, or
 *  (at your option) any later version.
 */
package com.jpexs.decompiler.flash.gui.debugger;

import com.jpexs.decompiler.flash.SWF;
import com.jpexs.decompiler.flash.abc.ABC;
import com.jpexs.decompiler.flash.abc.avm2.AVM2Code;
import com.jpexs.decompiler.flash.abc.avm2.OffsetUpdater;
import com.jpexs.decompiler.flash.abc.avm2.instructions.AVM2Instruction;
import com.jpexs.decompiler.flash.abc.avm2.instructions.AVM2Instructions;
import com.jpexs.decompiler.flash.abc.types.ClassInfo;
import com.jpexs.decompiler.flash.abc.types.InstanceInfo;
import com.jpexs.decompiler.flash.abc.types.MethodBody;
import com.jpexs.decompiler.flash.abc.types.MethodInfo;
import com.jpexs.decompiler.flash.abc.types.Multiname;
import com.jpexs.decompiler.flash.abc.types.Namespace;
import com.jpexs.decompiler.flash.abc.types.ScriptInfo;
import com.jpexs.decompiler.flash.abc.types.traits.Trait;
import com.jpexs.decompiler.flash.abc.types.traits.TraitClass;
import com.jpexs.decompiler.flash.abc.types.traits.TraitSlotConst;
import com.jpexs.decompiler.flash.tags.ABCContainerTag;
import com.jpexs.decompiler.flash.tags.DefineBinaryDataTag;
import com.jpexs.decompiler.flash.tags.DoABC2Tag;
import com.jpexs.decompiler.flash.tags.FileAttributesTag;
import com.jpexs.decompiler.flash.tags.SymbolClassTag;
import com.jpexs.decompiler.flash.tags.Tag;
import com.jpexs.helpers.ByteArrayRange;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;

/**
 * Preserves the original bytes read through Stage.loaderInfo or the movie's
 * document object. The returned LoaderInfo is remembered, so aliases and arguments do
 * not require interprocedural alias analysis. Other property lookups retain
 * their original instruction (including namespace and exception semantics).
 */
public final class OriginalSwfData {

    private static final String PREFIX = "com.jpexs.decompiler.flash.originaldata.pkg";

    private OriginalSwfData() {
    }

    public static boolean inject(SWF swf, byte[] originalData) {
        if (!swf.isAS3()) {
            return false;
        }
        List<ABCContainerTag> containers = new ArrayList<>(swf.getAbcList());
        for (ABCContainerTag container : containers) {
            if (container instanceof DoABC2Tag && ((DoABC2Tag) container).name.startsWith(PREFIX)) {
                return false; // Do not embed an already instrumented movie again.
            }
        }
        boolean candidate = false;
        search:
        for (ABCContainerTag container : containers) {
            for (MethodBody body : container.getABC().bodies) {
                for (AVM2Instruction ins : body.getCode().code) {
                    ABC abc = container.getABC();
                    if (isCandidate(abc, ins)) {
                        Multiname name = abc.constants.getMultiname(ins.operands[0]);
                        if (name.kind == Multiname.MULTINAMEL
                                || "bytes".equals(abc.constants.getString(name.name_index))) {
                            candidate = true;
                            break search;
                        }
                    }
                }
            }
        }
        if (!candidate) {
            return false;
        }
        String pkg = PREFIX + UUID.randomUUID().toString().replace("-", "");
        Multiname rootName = null;
        ABC rootAbc = null;
        String documentClass = swf.getDocumentClass();
        for (ABCContainerTag container : containers) {
            ABC abc = container.getABC();
            for (InstanceInfo instance : abc.instance_info) {
                Multiname name = abc.constants.getMultiname(instance.name_index);
                if (name != null && name.kind == Multiname.QNAME && documentClass != null
                        && documentClass.equals(name.getNameWithNamespace(new LinkedHashSet<>(),
                                abc, abc.constants, true).toRawString())) {
                    rootName = name;
                    rootAbc = abc;
                    break;
                }
            }
        }
        DoABC2Tag definition = createDefinition(swf, pkg);
        DefineBinaryDataTag binary = new DefineBinaryDataTag(swf);
        binary.binaryData = new ByteArrayRange(originalData.clone());
        SymbolClassTag linkage = new SymbolClassTag(swf);
        linkage.tags.add(binary.getCharacterId());
        linkage.names.add(pkg + ".OriginalData");
        // addTag does not assign the parent timeline. Debugger insertion uses
        // addTagBefore(firstAbc), which requires this link on the new first ABC.
        binary.setTimelined(swf);
        definition.setTimelined(swf);
        linkage.setTimelined(swf);

        for (ABCContainerTag container : containers) {
            ABC abc = container.getABC();
            int rootType = 0;
            if (rootName != null) {
                Namespace namespace = rootAbc.constants.getNamespace(rootName.namespace_index);
                rootType = abc.constants.getQnameId(rootAbc.constants.getString(rootName.name_index),
                        namespace.kind, rootAbc.constants.getString(namespace.name_index), true);
            }
            if (rewrite(abc, pkg, rootType)) {
                ((Tag) container).setModified(true);
            }
        }
        // Make the binary and its linkage available even to eager original ABCs.
        int position = 0;
        for (int i = 0; i < swf.getTags().size(); i++) {
            if (swf.getTags().get(i) instanceof FileAttributesTag) {
                position = i + 1;
                break;
            }
        }
        swf.addTag(position, binary);
        swf.addTag(position + 1, definition);
        swf.addTag(position + 2, linkage);
        swf.clearAbcListCache();
        return true;
    }

    private static DoABC2Tag createDefinition(SWF swf, String pkg) {
        DoABC2Tag tag = new DoABC2Tag(swf);
        tag.name = pkg;
        tag.flags = 1;
        ABC abc = tag.getABC();
        int name = abc.constants.getQnameId("OriginalData", Namespace.KIND_PACKAGE, pkg, true);
        int byteArray = abc.constants.getQnameId("ByteArray", Namespace.KIND_PACKAGE, "flash.utils", true);
        int object = abc.constants.getPublicQnameId("Object", true);
        int length = abc.constants.getPublicQnameId("length", true);
        int position = abc.constants.getPublicQnameId("position", true);
        int writeByte = abc.constants.getPublicQnameId("writeByte", true);
        InstanceInfo instance = new InstanceInfo();
        instance.name_index = name;
        instance.super_index = byteArray;
        instance.flags = InstanceInfo.CLASS_SEALED;
        instance.interfaces = new int[0];
        // Force a writable buffer for this instance. Flash can otherwise reuse
        // the embedded payload's storage for subsequent instances after an
        // indexed write. Appending one byte and truncating detaches that buffer.
        instance.iinit_index = method(abc, 5, 1, 2, 2,
                ins(AVM2Instructions.GetLocal0), ins(AVM2Instructions.PushScope),
                ins(AVM2Instructions.GetLocal0), ins(AVM2Instructions.ConstructSuper, 0),
                ins(AVM2Instructions.GetLocal0), ins(AVM2Instructions.GetProperty, length),
                ins(AVM2Instructions.SetLocal1),
                ins(AVM2Instructions.GetLocal0), ins(AVM2Instructions.GetLocal1),
                ins(AVM2Instructions.SetProperty, position),
                ins(AVM2Instructions.GetLocal0), ins(AVM2Instructions.PushByte, 0),
                ins(AVM2Instructions.CallPropVoid, writeByte, 1),
                ins(AVM2Instructions.GetLocal0), ins(AVM2Instructions.GetLocal1),
                ins(AVM2Instructions.SetProperty, length),
                ins(AVM2Instructions.GetLocal0), ins(AVM2Instructions.PushByte, 0),
                ins(AVM2Instructions.SetProperty, position),
                ins(AVM2Instructions.ReturnVoid));
        abc.instance_info.add(instance);
        ClassInfo clazz = new ClassInfo();
        TraitSlotConst info = new TraitSlotConst();
        info.name_index = abc.constants.getPublicQnameId("stageLoaderInfo", true);
        info.kindType = Trait.TRAIT_SLOT;
        info.slot_id = 1;
        info.type_index = abc.constants.getQnameId("LoaderInfo", Namespace.KIND_PACKAGE, "flash.display", true);
        clazz.static_traits.traits.add(info);
        TraitSlotConst documentInfo = new TraitSlotConst();
        documentInfo.name_index = abc.constants.getPublicQnameId("documentLoaderInfo", true);
        documentInfo.kindType = Trait.TRAIT_SLOT;
        documentInfo.slot_id = 2;
        documentInfo.type_index = info.type_index;
        clazz.static_traits.traits.add(documentInfo);
        clazz.cinit_index = method(abc, 4, 1, 1, 1,
                ins(AVM2Instructions.GetLocal0), ins(AVM2Instructions.PushScope), ins(AVM2Instructions.ReturnVoid));
        abc.class_info.add(clazz);
        ScriptInfo script = new ScriptInfo();
        TraitClass trait = new TraitClass();
        trait.name_index = name;
        trait.kindType = Trait.TRAIT_CLASS;
        trait.slot_id = 1;
        trait.class_info = 0;
        script.traits.traits.add(trait);
        // The script captures the global scope and both ByteArray ancestors.
        // The class initializer inherits four scopes, the constructor five.
        script.init_index = method(abc, 1, 3, 2, 1,
                ins(AVM2Instructions.GetLocal0), ins(AVM2Instructions.PushScope),
                ins(AVM2Instructions.GetScopeObject, 0),
                ins(AVM2Instructions.GetLex, object), ins(AVM2Instructions.PushScope),
                ins(AVM2Instructions.GetLex, byteArray), ins(AVM2Instructions.PushScope),
                ins(AVM2Instructions.GetLex, byteArray), ins(AVM2Instructions.NewClass, 0),
                ins(AVM2Instructions.PopScope), ins(AVM2Instructions.PopScope),
                ins(AVM2Instructions.InitProperty, name), ins(AVM2Instructions.ReturnVoid));
        abc.script_info.add(script);
        return tag;
    }

    private static int method(ABC abc, int scope, int extraScope, int stack, int registers, AVM2Instruction... instructions) {
        int index = abc.method_info.size();
        abc.method_info.add(new MethodInfo());
        MethodBody body = new MethodBody();
        body.setAbc(abc);
        body.method_info = index;
        body.max_regs = registers;
        body.max_stack = stack;
        body.init_scope_depth = scope;
        body.max_scope_depth = scope + extraScope;
        body.getCode().code.addAll(Arrays.asList(instructions));
        body.getCode().markOffsets();
        body.setModified();
        abc.bodies.add(body);
        return index;
    }

    static boolean rewrite(ABC abc, String pkg) {
        return rewrite(abc, pkg, 0);
    }

    private static boolean rewrite(ABC abc, String pkg, int rootType) {
        boolean changed = false;
        int original = abc.constants.getQnameId("OriginalData", Namespace.KIND_PACKAGE, pkg, true);
        int loaderInfo = abc.constants.getQnameId("LoaderInfo", Namespace.KIND_PACKAGE, "flash.display", true);
        int stage = abc.constants.getQnameId("Stage", Namespace.KIND_PACKAGE, "flash.display", true);
        int displayObject = abc.constants.getQnameId("DisplayObject", Namespace.KIND_PACKAGE, "flash.display", true);
        int root = abc.constants.getPublicQnameId("root", true);
        int constructor = abc.constants.getPublicQnameId("constructor", true);
        int savedInfo = abc.constants.getPublicQnameId("stageLoaderInfo", true);
        int documentInfo = abc.constants.getPublicQnameId("documentLoaderInfo", true);
        int bytes = abc.constants.getStringId("bytes", true);
        int infoName = abc.constants.getStringId("loaderInfo", true);
        for (MethodBody body : abc.bodies) {
            AVM2Code code = body.getCode();
            boolean bodyChanged = false;
            int receiver = body.max_regs;
            int property = receiver + 1;
            List<AVM2Instruction> rewritten = new ArrayList<>();
            TreeMap<Long, Long> offsets = new TreeMap<>();
            long nextAddress = 0;
            long oldEnd = 0;
            for (AVM2Instruction old : code.code) {
                offsets.put(old.getAddress(), nextAddress);
                oldEnd = old.getAddress() + old.getBytesLength();
                if (!isCandidate(abc, old)) {
                    rewritten.add(old);
                    nextAddress += old.getBytesLength();
                    continue;
                }
                boolean late = abc.constants.getMultiname(old.operands[0]).kind == Multiname.MULTINAMEL;
                boolean readsBytes = late || "bytes".equals(abc.constants.getString(
                        abc.constants.getMultiname(old.operands[0]).name_index));
                List<AVM2Instruction> replacement = new ArrayList<>();
                if (late) {
                    replacement.add(ins(AVM2Instructions.SetLocal, property));
                }
                replacement.add(ins(AVM2Instructions.SetLocal, receiver));
                List<AVM2Instruction> fallbackBranches = new ArrayList<>();
                List<AVM2Instruction> doneBranches = new ArrayList<>();
                AVM2Instruction bytesEntry = ins(AVM2Instructions.Nop);
                AVM2Instruction infoEntry = ins(AVM2Instructions.Nop);
                AVM2Instruction bytesRoute = null;
                AVM2Instruction infoRoute = null;
                AVM2Instruction stageRoute = null;
                AVM2Instruction captureInfo = ins(AVM2Instructions.GetLocal, receiver);
                AVM2Instruction infoMatched = null;
                AVM2Instruction constructBytes = ins(AVM2Instructions.GetLex, original);
                AVM2Instruction documentRoute = null;
                AVM2Instruction saveDocument = ins(AVM2Instructions.SetProperty, documentInfo);
                if (late) {
                    replacement.add(ins(AVM2Instructions.GetLocal, property));
                    replacement.add(ins(AVM2Instructions.PushString, bytes));
                    bytesRoute = ins(AVM2Instructions.IfStrictEq, 0);
                    replacement.add(bytesRoute);
                    replacement.add(ins(AVM2Instructions.GetLocal, property));
                    replacement.add(ins(AVM2Instructions.PushString, infoName));
                    infoRoute = ins(AVM2Instructions.IfStrictEq, 0);
                    replacement.add(infoRoute);
                    AVM2Instruction unknownName = ins(AVM2Instructions.Jump, 0);
                    replacement.add(unknownName);
                    fallbackBranches.add(unknownName);
                }
                if (readsBytes) {
                    replacement.add(bytesEntry);
                    replacement.add(ins(AVM2Instructions.GetLocal, receiver));
                    replacement.add(ins(AVM2Instructions.IsType, loaderInfo));
                    AVM2Instruction notInfo = ins(AVM2Instructions.IfFalse, 0);
                    replacement.add(notInfo);
                    fallbackBranches.add(notInfo);
                    replacement.add(ins(AVM2Instructions.GetLocal, receiver));
                    replacement.add(ins(AVM2Instructions.GetLex, original));
                    replacement.add(ins(AVM2Instructions.GetProperty, savedInfo));
                    infoMatched = ins(AVM2Instructions.IfStrictEq, 0);
                    replacement.add(infoMatched);
                    replacement.add(ins(AVM2Instructions.GetLocal, receiver));
                    replacement.add(ins(AVM2Instructions.GetLex, original));
                    replacement.add(ins(AVM2Instructions.GetProperty, documentInfo));
                    AVM2Instruction otherInfo = ins(AVM2Instructions.IfStrictNe, 0);
                    replacement.add(otherInfo);
                    fallbackBranches.add(otherInfo);
                    replacement.add(constructBytes);
                    replacement.add(ins(AVM2Instructions.Construct, 0));
                    AVM2Instruction done = ins(AVM2Instructions.Jump, 0);
                    replacement.add(done);
                    doneBranches.add(done);
                }
                if (!readsBytes || late) {
                    replacement.add(infoEntry);
                    replacement.add(ins(AVM2Instructions.GetLocal, receiver));
                    replacement.add(ins(AVM2Instructions.IsType, stage));
                    if (rootType == 0) {
                        AVM2Instruction notStage = ins(AVM2Instructions.IfFalse, 0);
                        replacement.add(notStage);
                        fallbackBranches.add(notStage);
                    } else {
                        stageRoute = ins(AVM2Instructions.IfTrue, 0);
                        replacement.add(stageRoute);
                        // Only the document instance belongs to this movie.
                        // Do not substitute bytes for another loaded movie, a
                        // child display object, or a separately loaded subclass.
                        replacement.add(ins(AVM2Instructions.GetLocal, receiver));
                        replacement.add(ins(AVM2Instructions.IsType, displayObject));
                        AVM2Instruction notDisplay = ins(AVM2Instructions.IfFalse, 0);
                        replacement.add(notDisplay);
                        fallbackBranches.add(notDisplay);
                        replacement.add(ins(AVM2Instructions.GetLocal, receiver));
                        replacement.add(ins(AVM2Instructions.GetProperty, root));
                        replacement.add(ins(AVM2Instructions.GetLocal, receiver));
                        AVM2Instruction notRoot = ins(AVM2Instructions.IfStrictNe, 0);
                        replacement.add(notRoot);
                        fallbackBranches.add(notRoot);
                        replacement.add(ins(AVM2Instructions.GetLocal, receiver));
                        replacement.add(ins(AVM2Instructions.IsType, rootType));
                        AVM2Instruction otherMovie = ins(AVM2Instructions.IfFalse, 0);
                        replacement.add(otherMovie);
                        fallbackBranches.add(otherMovie);
                        replacement.add(ins(AVM2Instructions.GetLocal, receiver));
                        replacement.add(ins(AVM2Instructions.GetProperty, constructor));
                        replacement.add(ins(AVM2Instructions.GetLex, rootType));
                        AVM2Instruction otherClass = ins(AVM2Instructions.IfStrictNe, 0);
                        replacement.add(otherClass);
                        fallbackBranches.add(otherClass);
                    }
                    replacement.add(captureInfo);
                    if (late) {
                        replacement.add(ins(AVM2Instructions.GetLocal, property));
                    }
                    replacement.add(ins(AVM2Instructions.GetProperty, old.operands[0]));
                    replacement.add(ins(AVM2Instructions.Dup));
                    replacement.add(ins(AVM2Instructions.GetLex, original));
                    replacement.add(ins(AVM2Instructions.Swap));
                    if (rootType != 0) {
                        replacement.add(ins(AVM2Instructions.GetLocal, receiver));
                        replacement.add(ins(AVM2Instructions.IsType, stage));
                        documentRoute = ins(AVM2Instructions.IfFalse, 0);
                        replacement.add(documentRoute);
                    }
                    replacement.add(ins(AVM2Instructions.SetProperty, savedInfo));
                    AVM2Instruction done = ins(AVM2Instructions.Jump, 0);
                    replacement.add(done);
                    doneBranches.add(done);
                    if (rootType != 0) {
                        replacement.add(saveDocument);
                        AVM2Instruction documentDone = ins(AVM2Instructions.Jump, 0);
                        replacement.add(documentDone);
                        doneBranches.add(documentDone);
                    }
                }
                AVM2Instruction fallback = ins(AVM2Instructions.GetLocal, receiver);
                replacement.add(fallback);
                if (late) {
                    replacement.add(ins(AVM2Instructions.GetLocal, property));
                }
                replacement.add(ins(AVM2Instructions.GetProperty, old.operands[0]));
                AVM2Instruction end = ins(AVM2Instructions.Kill, receiver);
                replacement.add(end);
                if (late) {
                    replacement.add(ins(AVM2Instructions.Kill, property));
                }
                for (AVM2Instruction instruction : replacement) {
                    instruction.setAddress(nextAddress);
                    nextAddress += instruction.getBytesLength();
                }
                for (AVM2Instruction branch : fallbackBranches) {
                    target(branch, fallback);
                }
                for (AVM2Instruction branch : doneBranches) {
                    target(branch, end);
                }
                if (late) {
                    target(bytesRoute, bytesEntry);
                    target(infoRoute, infoEntry);
                }
                if (stageRoute != null) {
                    target(stageRoute, captureInfo);
                }
                if (infoMatched != null) {
                    target(infoMatched, constructBytes);
                }
                if (documentRoute != null) {
                    target(documentRoute, saveDocument);
                }
                rewritten.addAll(replacement);
                bodyChanged = true;
            }
            if (bodyChanged) {
                offsets.put(oldEnd, nextAddress);
                // Relocate once per body rather than once per inserted
                // instruction. Large obfuscated methods can have thousands of
                // dynamic lookups, making repeated insertion prohibitively slow.
                code.updateOffsets(new OffsetUpdater() {
                    @Override
                    public long updateInstructionOffset(long address) {
                        Map.Entry<Long, Long> entry = offsets.floorEntry(address);
                        return entry == null ? address : entry.getValue() + address - entry.getKey();
                    }

                    @Override
                    public int updateOperandOffset(long address, long target, int offset) {
                        if (address < 0) {
                            return (int) updateInstructionOffset(target);
                        }
                        return (int) (offset + updateInstructionOffset(target) - target
                                - updateInstructionOffset(address) + address);
                    }
                }, body);
                code.code = rewritten;
                body.max_regs += 2;
                body.max_stack += 3;
                body.setModified();
                changed = true;
            }
        }
        return changed;
    }

    private static void target(AVM2Instruction branch, AVM2Instruction target) {
        branch.operands[0] = (int) (target.getAddress() - branch.getAddress() - branch.getBytesLength());
    }

    private static boolean isCandidate(ABC abc, AVM2Instruction instruction) {
        if (instruction.definition.instructionCode != AVM2Instructions.GetProperty
                || instruction.operands == null || instruction.operands.length == 0) {
            return false;
        }
        int index = instruction.operands[0];
        if (index <= 0 || index >= abc.constants.getMultinameCount()) {
            return false;
        }
        Multiname name = abc.constants.getMultiname(index);
        if (name == null || (name.kind != Multiname.QNAME && name.kind != Multiname.MULTINAME
                && name.kind != Multiname.MULTINAMEL)) {
            return false;
        }
        if (name.kind != Multiname.MULTINAMEL && (name.name_index <= 0
                || name.name_index >= abc.constants.getStringCount()
                || (!"bytes".equals(abc.constants.getString(name.name_index))
                && !"loaderInfo".equals(abc.constants.getString(name.name_index))))) {
            return false;
        }
        int[] namespaces;
        if (name.kind == Multiname.QNAME) {
            namespaces = new int[]{name.namespace_index};
        } else {
            if (name.namespace_set_index <= 0 || name.namespace_set_index >= abc.constants.getNamespaceSetCount()
                    || abc.constants.getNamespaceSet(name.namespace_set_index) == null) {
                return false;
            }
            namespaces = abc.constants.getNamespaceSet(name.namespace_set_index).namespaces;
        }
        if (namespaces == null) {
            return false;
        }
        // The runtime checks admit only native Stage/LoaderInfo objects.
        // Other namespaces in the set cannot shadow their native properties.
        for (int nsIndex : namespaces) {
            if (nsIndex <= 0 || nsIndex >= abc.constants.getNamespaceCount()) {
                continue;
            }
            Namespace ns = abc.constants.getNamespace(nsIndex);
            if (ns != null && ns.kind == Namespace.KIND_PACKAGE
                    && ns.name_index >= 0 && ns.name_index < abc.constants.getStringCount()
                    && "".equals(abc.constants.getString(ns.name_index))) {
                return true;
            }
        }
        return false;
    }

    private static AVM2Instruction ins(int opcode, int... operands) {
        return new AVM2Instruction(0, opcode, operands);
    }
}
