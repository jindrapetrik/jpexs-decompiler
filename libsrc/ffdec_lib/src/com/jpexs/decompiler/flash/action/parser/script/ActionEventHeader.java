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
package com.jpexs.decompiler.flash.action.parser.script;

import com.jpexs.decompiler.flash.action.parser.ActionParseException;
import com.jpexs.decompiler.flash.types.BUTTONCONDACTION;
import com.jpexs.decompiler.flash.types.CLIPACTIONRECORD;
import com.jpexs.decompiler.flash.types.CLIPEVENTFLAGS;
import java.io.IOException;

/** Shared event header grammar for the compiler and editor. */
final class ActionEventHeader {

    final CLIPEVENTFLAGS flags = new CLIPEVENTFLAGS();
    int keyCode;

    static boolean isHandler(ParsedSymbol symbol) {
        return symbol.type == SymbolType.IDENTIFIER && ("on".equals(symbol.value) || "onClipEvent".equals(symbol.value));
    }

    ActionEventHeader(ActionScriptLexer lexer, ParsedSymbol handler, boolean button) throws IOException, ActionParseException {
        boolean clipEvent = "onClipEvent".equals(handler.value);
        if (!isHandler(handler) || (button && clipEvent)) {
            throw new ActionParseException(button ? "on expected" : "on or onClipEvent expected", lexer.yyline(), handler.position);
        }
        require(lexer, SymbolType.PARENT_OPEN);
        ParsedSymbol event = require(lexer, SymbolType.IDENTIFIER);
        if (clipEvent) {
            switch ((String) event.value) {
                case "keyUp":
                    flags.clipEventKeyUp = true;
                    break;
                case "keyDown":
                    flags.clipEventKeyDown = true;
                    break;
                case "mouseUp":
                    flags.clipEventMouseUp = true;
                    break;
                case "mouseDown":
                    flags.clipEventMouseDown = true;
                    break;
                case "mouseMove":
                    flags.clipEventMouseMove = true;
                    break;
                case "unload":
                    flags.clipEventUnload = true;
                    break;
                case "enterFrame":
                    flags.clipEventEnterFrame = true;
                    break;
                case "load":
                    flags.clipEventLoad = true;
                    break;
                case "data":
                    flags.clipEventData = true;
                    break;
                // Additional SWF clip flags outside the AS2 language reference.
                case "initialize":
                    flags.clipEventInitialize = true;
                    break;
                case "construct":
                    flags.clipEventConstruct = true;
                    break;
                default:
                    throw new ActionParseException("Invalid onClipEvent event " + event.value, lexer.yyline(), event.position);
            }
            require(lexer, SymbolType.PARENT_CLOSE);
            return;
        }

        while (true) {
            switch ((String) event.value) {
                case "press":
                    flags.clipEventPress = true;
                    break;
                case "release":
                    flags.clipEventRelease = true;
                    break;
                case "releaseOutside":
                    flags.clipEventReleaseOutside = true;
                    break;
                case "rollOver":
                    flags.clipEventRollOver = true;
                    break;
                case "rollOut":
                    flags.clipEventRollOut = true;
                    break;
                case "dragOut":
                    flags.clipEventDragOut = true;
                    break;
                case "dragOver":
                    flags.clipEventDragOver = true;
                    break;
                case "keyPress":
                    if (flags.clipEventKeyPress) {
                        throw new ActionParseException("Only one keyPress per handler is allowed", lexer.yyline(), event.position);
                    }
                    ParsedSymbol key = require(lexer, SymbolType.STRING);
                    Integer code = CLIPACTIONRECORD.stringToKey((String) key.value);
                    if (code == null || code > 255 || (button && (code == 0 || code > 127))) {
                        throw new ActionParseException("Invalid key", lexer.yyline(), key.position);
                    }
                    flags.clipEventKeyPress = true;
                    keyCode = code;
                    break;
                default:
                    throw new ActionParseException("Invalid on event " + event.value, lexer.yyline(), event.position);
            }
            ParsedSymbol separator = lexer.lex();
            if (separator.type == SymbolType.PARENT_CLOSE) {
                return;
            }
            if (separator.type != SymbolType.COMMA) {
                throw new ActionParseException("Comma or closing parenthesis expected", lexer.yyline(), separator.position);
            }
            event = require(lexer, SymbolType.IDENTIFIER);
        }
    }

    private static ParsedSymbol require(ActionScriptLexer lexer, SymbolType type) throws IOException, ActionParseException {
        ParsedSymbol symbol = lexer.lex();
        if (symbol.type != type) {
            throw new ActionParseException(type + " expected but " + symbol.type + " found", lexer.yyline(), symbol.position);
        }
        return symbol;
    }

    void applyTo(BUTTONCONDACTION button) {
        button.condOverUpToOverDown = flags.clipEventPress;
        button.condOverDownToOverUp = flags.clipEventRelease;
        button.condOutDownToIdle = flags.clipEventReleaseOutside;
        button.condIdleToOverUp = flags.clipEventRollOver;
        button.condOverUpToIddle = flags.clipEventRollOut;
        // Both normal and menu transitions decompile to the same drag events.
        button.condOverDownToOutDown = flags.clipEventDragOut && (button.condOverDownToOutDown || !button.condOverDownToIdle);
        button.condOverDownToIdle &= flags.clipEventDragOut;
        button.condOutDownToOverDown = flags.clipEventDragOver && (button.condOutDownToOverDown || !button.condIdleToOverDown);
        button.condIdleToOverDown &= flags.clipEventDragOver;
        button.condKeyPress = keyCode;
    }
}
