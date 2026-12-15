/*
 * SicMu Player - Lightweight music player for Android
 * Copyright (C) 2026  Haoke Community Optimization
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 */

package souch.smp;

import org.junit.Test;

import java.util.Locale;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class AppLocaleHelperTest {

    @Test
    public void primaryChineseVariantsMapToSimplifiedChinese() {
        assertEquals(Locale.SIMPLIFIED_CHINESE, AppLocaleHelper.resolveAppLocaleFromLanguageTags("zh"));
        assertEquals(Locale.SIMPLIFIED_CHINESE, AppLocaleHelper.resolveAppLocaleFromLanguageTags("zh-CN", "en-US"));
        assertEquals(Locale.SIMPLIFIED_CHINESE, AppLocaleHelper.resolveAppLocaleFromLanguageTags("zh-TW", "en-US"));
        assertEquals(Locale.SIMPLIFIED_CHINESE, AppLocaleHelper.resolveAppLocaleFromLanguageTags("zh-HK"));
        assertEquals(Locale.SIMPLIFIED_CHINESE, AppLocaleHelper.resolveAppLocaleFromLanguageTags("zh-Hant-TW"));
        assertEquals(Locale.SIMPLIFIED_CHINESE, AppLocaleHelper.resolveAppLocaleFromLanguageTags("zh_SG"));
    }

    @Test
    public void primaryEnglishAndNonChineseNeverBiasedBySecondaryChinese() {
        assertEquals(Locale.ENGLISH, AppLocaleHelper.resolveAppLocaleFromLanguageTags("en-US", "zh-CN"));
        assertEquals(Locale.ENGLISH, AppLocaleHelper.resolveAppLocaleFromLanguageTags("en-GB", "zh-TW"));
        assertEquals(Locale.ENGLISH, AppLocaleHelper.resolveAppLocaleFromLanguageTags("ja-JP", "zh-TW"));
        assertEquals(Locale.ENGLISH, AppLocaleHelper.resolveAppLocaleFromLanguageTags("fr-FR", "zh-CN"));
        assertEquals(Locale.ENGLISH, AppLocaleHelper.resolveAppLocaleFromLanguageTags());
        assertEquals(Locale.ENGLISH, AppLocaleHelper.resolveAppLocaleFromLanguageTags((String) null));
    }

    @Test
    public void rootFolderBoundaryMatchingIsExact() {
        String roots = "/storage/emulated/0/Music;/storage/1234-5678/Audio/";
        assertTrue(Path.isPathInRootFolders("/storage/emulated/0/Music/Album/01.flac", roots));
        assertTrue(Path.isPathInRootFolders("/storage/1234-5678/Audio/track.mp3", roots));
        assertFalse(Path.isPathInRootFolders("/storage/emulated/0/MusicBackup/01.mp3", roots));
        assertFalse(Path.isPathInRootFolders("/storage/emulated/0/Recordings/rec.m4a", roots));
        assertTrue(Path.isPathInRootFolders("/anything/song.mp3", ""));
    }
}
