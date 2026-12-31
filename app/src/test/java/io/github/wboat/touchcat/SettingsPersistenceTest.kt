package io.github.wboat.touchcat

import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.PreferencesFileSerializer
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.mutablePreferencesOf
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import java.io.ByteArrayOutputStream
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SettingsPersistenceTest {
    private fun reopen(settings: Preferences): Preferences = runBlocking {
        val bytes = ByteArrayOutputStream()
        PreferencesFileSerializer.writeTo(settings, bytes)
        PreferencesFileSerializer.readFrom(bytes.toByteArray().inputStream())
    }

    @Test fun oldSettingsSurviveFirstEditAndRepeatedStarts() {
        // Use the actual 0.7.1 names and ordinals independently of the current writer.
        val p = mutablePreferencesOf()
        p[intPreferencesKey("coat")] = 9
        p[floatPreferencesKey("size_percent")] = 112.875f
        p[intPreferencesKey("size")] = 0
        p[intPreferencesKey("toy")] = 3
        p[booleanPreferencesKey("yarn")] = false
        p[booleanPreferencesKey("fun")] = false
        p[intPreferencesKey("reactions")] = 10
        p[booleanPreferencesKey("sounds")] = true
        p[intPreferencesKey("volume")] = 1
        p[booleanPreferencesKey("blank_tap")] = true
        p[booleanPreferencesKey("follow_debug")] = true
        p[booleanPreferencesKey("show_cursor")] = true
        p[intPreferencesKey("play_scene")] = 2
        p[booleanPreferencesKey("power_saving")] = true
        p[booleanPreferencesKey("hide_from_recents")] = true
        p[intPreferencesKey("follow_mode")] = 3
        p[intPreferencesKey("window_opacity")] = 10
        p[intPreferencesKey("scroll_opacity")] = 33
        p[intPreferencesKey("play_opacity")] = 57
        p[intPreferencesKey("wallpaper_opacity")] = 81
        p[stringPreferencesKey("wallpaper_uri")] = "content://test/wallpaper"
        p[booleanPreferencesKey("wallpaper_video")] = true
        p[booleanPreferencesKey("wallpaper_draw_when_covered")] = true
        p[floatPreferencesKey("crop_x")] = .25f
        p[floatPreferencesKey("crop_y")] = .875f
        p[floatPreferencesKey("crop_zoom")] = 5f
        p[stringSetPreferencesKey("apps")] = setOf("com.example.one", "com.example.two")
        p[stringSetPreferencesKey("touch_apps")] = setOf("com.example.older")
        p[stringPreferencesKey("other")] = "unrelated"

        val old = CatSettings(coat = 9, size = 112.875f, toy = 3, yarn = false, funEnabled = false,
            reactions = 10, sounds = true, volume = 1, blankTap = true, followDebug = true, showCursor = true,
            scene = 2, powerSaving = true, hideFromRecents = true, follow = FollowMode.FULLSCREEN,
            windowOpacity = 10, scrollOpacity = 33, playOpacity = 57, wallpaperOpacity = 81,
            wallpaperUri = "content://test/wallpaper", wallpaperVideo = true, drawWhenCovered = true,
            cropX = .25f, cropY = .875f, cropZoom = 5f, apps = setOf("com.example.one", "com.example.two"))
        val initial = CatPreferences.read(reopen(p))
        assertEquals(old, initial)
        assertEquals(false, initial.wallpaperScroll)
        val edited = initial.copy(voiceVolume = 0, wallpaperScroll = true)
        CatPreferences.write(p, edited)
        assertEquals(true, p[booleanPreferencesKey("wallpaper_scroll")])
        assertNull(p[intPreferencesKey("size")])
        assertNull(p[stringSetPreferencesKey("touch_apps")])
        assertEquals("unrelated", p[stringPreferencesKey("other")])
        val first = p.toPreferences()
        repeat(3) {
            val reopened = CatPreferences.read(reopen(p))
            assertEquals(edited, reopened)
            CatPreferences.write(p, reopened)
            assertEquals(first, p.toPreferences())
        }
    }

    @Test fun eachModesFrameRateSurvivesRestartAndRespectsPowerSaving() {
        val p = mutablePreferencesOf()
        assertEquals(false, CatPreferences.read(p).matchRefreshRate)
        val selected = CatSettings().withFrameRate(MATCH_DISPLAY)
            .copy(follow = FollowMode.SCROLL).withFrameRate(90)
            .copy(follow = FollowMode.WALLPAPER).withFrameRate(45)
            .copy(follow = FollowMode.FULLSCREEN).withFrameRate(144)
        CatPreferences.write(p, selected)
        val loaded = CatPreferences.read(reopen(p))
        assertEquals(selected, loaded)
        assertEquals(true, loaded.copy(follow = FollowMode.WINDOW).matchRefreshRate)
        assertEquals(90, loaded.copy(follow = FollowMode.SCROLL).frameRateLimit)
        assertEquals(45, loaded.forWallpaper(true, 100, 100, true, false)?.frameRateLimit)
        assertEquals(144, loaded.frameRateLimit)
        p[booleanPreferencesKey("power_saving")] = true
        val saving = CatPreferences.read(reopen(p))
        assertEquals(0, saving.frameRateLimit)
        assertEquals(false, saving.copy(follow = FollowMode.WINDOW).matchRefreshRate)
        assertEquals(false, saving.withFrameRate(MATCH_DISPLAY).powerSaving)
        p[intPreferencesKey("frame_rate_scroll")] = 9999
        assertEquals(0, CatPreferences.read(reopen(p)).copy(follow = FollowMode.SCROLL).frameRate)
    }

    @Test fun wallpaperSceneDoesNotChangePlaySceneOrOverrideAnExternalSource() {
        val p = mutablePreferencesOf()
        for (index in 0..2) {
            val setting = CatSettings(wallpaperScene = index, scene = (index + 1) % 3,
                cropX = .15f, cropZoom = 1.4f, wallpaperScroll = true)
            CatPreferences.write(p, setting)
            assertEquals(setting, CatPreferences.read(reopen(p)))
        }
        p[intPreferencesKey("wallpaper_scene")] = 19
        assertEquals(-1, CatPreferences.read(reopen(p)).wallpaperScene)
        p[intPreferencesKey("wallpaper_scene")] = 1
        p[stringPreferencesKey("wallpaper_uri")] = "content://test/panorama"
        assertEquals(-1, CatPreferences.read(reopen(p)).wallpaperScene)
    }

    @Test fun oldPresetsAndAppSelectionsMigrateWithoutRevivingStaleApps() {
        val p = mutablePreferencesOf()
        assertEquals(CatSettings(), CatPreferences.read(p))
        val legacy = stringSetPreferencesKey("touch_apps")
        val apps = stringSetPreferencesKey("apps")
        p[legacy] = emptySet()
        assertNull(CatPreferences.read(p).apps)
        for ((index, scale) in listOf(.55f, .78f, 1.16f).withIndex()) {
            p[intPreferencesKey("size")] = index
            p[floatPreferencesKey("size_percent")] = Float.NaN
            p[legacy] = setOf("com.example.legacy")
            p.remove(apps)
            val value = CatPreferences.read(p)
            assertEquals(scale, value.size * .0078f, .00001f)
            assertEquals(setOf("com.example.legacy"), value.apps)
            CatPreferences.write(p, value)
            assertEquals(value, CatPreferences.read(p.toPreferences()))
        }
        p[legacy] = setOf("com.example.legacy")
        p[apps] = emptySet()
        val none = CatPreferences.read(p)
        assertEquals(emptySet<String>(), none.apps)
        CatPreferences.write(p, none)
        assertEquals(emptySet<String>(), CatPreferences.read(p).apps)
        CatPreferences.write(p, none.copy(apps = null))
        assertNull(CatPreferences.read(p).apps)
    }

    @Test fun newFieldsRoundTripAndCommandsNeverReachStorage() {
        val p = mutablePreferencesOf()
        val settings = CatSettings(coat = COAT_COUNT - 1, toy = 11,
            style = PetStyle(gear = gearBySlot.map { it.last() }, colors = List(8) { it + 1 },
                hero = 12, strength = 30, cooldownMs = 1550, reduceFlash = true, heroColor = 0x123456,
                trail = 1.2f, eyeScale = .9f, earScale = 1.1f, tailScale = .8f, headScale = 1.3f,
                eyeColor = 0xabc123, furColor = 0x123abc, accentColor = 0xffffff, pattern = 3),
            motion = MotionSettings(2.5f, .5f, .7f, 1.5f, 1.2f, .9f), play = PlaySettings(false, 150),
            voiceVolume = 37, actionVolume = 0,
            visits = VisitSettings(VisitMode.MANUAL, 4, relay = false, stay = true).withFriend(0, FriendLook(COAT_COUNT - 2)))
        CatPreferences.write(p, settings)
        val first = p.toPreferences()
        assertEquals(settings, CatPreferences.read(reopen(first)))
        for (command in listOf(12345L, -12346L)) {
            val requested = settings.copy(visitRequest = command)
            assertNull(requested.pendingChange(settings))
            assertNull(settings.pendingChange(requested))
            assertEquals(settings.copy(volume = 99), requested.copy(volume = 99).pendingChange(settings))
            CatPreferences.write(p, requested)
            assertEquals(first, p.toPreferences())
            assertEquals(settings, CatPreferences.read(reopen(p)))
            val hidden = requested.copy(drawWhenCovered = true).forWallpaper(false, 100, 100, true, false)
            assertEquals(0L, hidden?.visitRequest)
        }
    }

    @Test fun oldFirstFriendAndFourIndependentStylesSurviveLowerLimitsAndBadFields() {
        val p = mutablePreferencesOf(intPreferencesKey("preferred_visitor") to 12)
        val old = CatPreferences.read(p)
        assertEquals(listOf(FriendLook(12), null, null, null), old.visits.friends)
        val saved = old.copy(visits = old.visits.copy(limit = 1)
            .withFriend(1, FriendLook(12, PetStyle().wear(1, 111)))
            .withFriend(2, FriendLook(14, PetStyle(texture = "a".repeat(64))))
            .withFriend(3, FriendLook(17, PetStyle(eyeScale = 1.25f))))
        CatPreferences.write(p, saved)
        assertEquals(saved, CatPreferences.read(reopen(p)))
        p[stringPreferencesKey("visitor_style_1")] = "bad"
        p[intPreferencesKey("visitor_coat_3")] = COAT_COUNT
        assertEquals(saved.visits.withFriend(1, FriendLook(12)).withFriend(3, null), CatPreferences.read(p).visits)
        CatPreferences.write(p, saved.copy(visits = saved.visits.withFriend(2, null)))
        assertNull(p[stringPreferencesKey("visitor_style_2")])
        assertNull(CatPreferences.read(reopen(p)).visits.friends[2])
    }

    @Test fun invalidNumbersAndTypesRecoverPerField() {
        val p = mutablePreferencesOf()
        p[stringPreferencesKey("coat")] = "wrong type"
        p[intPreferencesKey("toy")] = 12
        p[intPreferencesKey("play_scene")] = -1
        p[intPreferencesKey("follow_mode")] = 99
        p[intPreferencesKey("volume")] = -5
        p[intPreferencesKey("voice_volume")] = -1
        p[intPreferencesKey("action_volume")] = 999
        p[intPreferencesKey("window_opacity")] = 1
        p[intPreferencesKey("scroll_opacity")] = 101
        p[intPreferencesKey("reactions")] = 17
        p[intPreferencesKey("visitor_limit")] = 0
        p[intPreferencesKey("preferred_visitor")] = COAT_COUNT
        p[intPreferencesKey("visit_mode")] = -1
        p[floatPreferencesKey("crop_x")] = Float.NEGATIVE_INFINITY
        p[floatPreferencesKey("crop_y")] = Float.NaN
        p[floatPreferencesKey("crop_zoom")] = Float.POSITIVE_INFINITY
        p[stringPreferencesKey("pet_style_v1")] = "{bad"
        p[stringPreferencesKey("play_v1")] = "bad,79"
        p[stringPreferencesKey("motion_v1")] = "NaN,,Infinity,-3,8,1.1"
        p[stringPreferencesKey("wallpaper_uri")] = "content://test/valid"
        val expected = CatSettings(volume = 1, voiceVolume = 0, windowOpacity = 10, reactions = 1,
            visits = VisitSettings(limit = 1), motion = MotionSettings(force = .5f, stiffness = 1.5f, damping = 1.1f),
            play = PlaySettings(true, 79), wallpaperUri = "content://test/valid")
        assertEquals(expected, CatPreferences.read(p))
        p[floatPreferencesKey("crop_x")] = -2f
        p[floatPreferencesKey("crop_y")] = 10f
        p[floatPreferencesKey("crop_zoom")] = 6f
        p[stringPreferencesKey("play_v1")] = "0,broken"
        val fixed = expected.copy(cropX = 0f, cropY = 1f, cropZoom = 5f, play = PlaySettings(false, 100))
        assertEquals(fixed, CatPreferences.read(p))
        CatPreferences.write(p, fixed)
        assertEquals(fixed, CatPreferences.read(p.toPreferences()))
    }
}
