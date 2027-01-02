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
package com.jpexs.decompiler.flash.importers;

/**
 * Listener for script importer progress.
 *
 * @author JPEXS
 */
public interface ScriptImporterProgressListener {
    
    /**
     * Called when script count is determined
     * @param scriptCount Script count
     */
    public void totalScriptCountDetermined(int scriptCount);

    /**
     * Called on script import start
     * @param scriptName 
     */
    public void scriptImportStart(String scriptName);
    
    /**
     * Called when script is imported.
     */
    public void scriptImported();

    /**
     * Called when script import error occurs.
     */
    public void scriptImportError();
}
