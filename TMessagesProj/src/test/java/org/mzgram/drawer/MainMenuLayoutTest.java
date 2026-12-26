package org.mzgram.drawer;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

public class MainMenuLayoutTest {

    @Test
    public void keepsHiddenMusicWhenBottomBarVisible() {
        List<Integer> visible = Arrays.asList(
                MainMenuItem.ARCHIVE.getId(),
                MainMenuItem.SAVED.getId(),
                MainMenuItem.SETTINGS.getId()
        );
        assertEquals(visible, MainMenuLayout.buildDrawerLayout(visible, false));
    }

    @Test
    public void insertsMusicBeforeSavedWhenBottomBarHidden() {
        List<Integer> visible = Collections.unmodifiableList(Arrays.asList(
                MainMenuItem.ARCHIVE.getId(),
                MainMenuItem.SAVED.getId(),
                MainMenuItem.SETTINGS.getId()
        ));
        List<Integer> expected = Arrays.asList(
                MainMenuItem.ARCHIVE.getId(),
                MainMenuItem.DEVICE_MUSIC.getId(),
                MainMenuItem.SAVED.getId(),
                MainMenuItem.SETTINGS.getId()
        );
        assertEquals(expected, MainMenuLayout.buildDrawerLayout(visible, true));
    }

    @Test
    public void insertsMusicAtStartWhenSavedMissingAndBottomBarHidden() {
        List<Integer> visible = Collections.unmodifiableList(Arrays.asList(
                MainMenuItem.ARCHIVE.getId(),
                MainMenuItem.SETTINGS.getId()
        ));
        List<Integer> expected = Arrays.asList(
                MainMenuItem.DEVICE_MUSIC.getId(),
                MainMenuItem.ARCHIVE.getId(),
                MainMenuItem.SETTINGS.getId()
        );
        assertEquals(expected, MainMenuLayout.buildDrawerLayout(visible, true));
    }

    @Test
    public void doesNotDuplicateMusicWhenAlreadyVisible() {
        List<Integer> visible = Arrays.asList(
                MainMenuItem.ARCHIVE.getId(),
                MainMenuItem.DEVICE_MUSIC.getId(),
                MainMenuItem.SAVED.getId()
        );
        assertEquals(visible, MainMenuLayout.buildDrawerLayout(visible, true));
    }
}
