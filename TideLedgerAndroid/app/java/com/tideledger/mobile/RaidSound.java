package com.tideledger.mobile;

import android.content.Context;
import android.content.res.AssetFileDescriptor;
import android.media.AudioAttributes;
import android.media.MediaPlayer;
import android.media.SoundPool;
import android.os.Handler;
import android.os.Looper;
import java.io.IOException;
import java.util.HashMap;
import java.util.Map;
import java.util.Random;

/**
 * Audio director. The native game publishes a single cue id; this class turns it
 * into layered samples (transient + tail + shell + mechanism), variants and
 * surface-aware footsteps instead of replaying one flat WAV per event.
 */
final class RaidSound {
    private final SoundPool pool;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Random random = new Random(20261206);
    private final Map<String,Integer> samples = new HashMap<>();
    private final Settings settings;

    private final int[] shot, shotSoft, shotRoom, shotFar;
    private final int[] footConcrete, footGravel, footMetal, footMud, cloth;
    private final int tail, tailRoom, shellA, shellB, boltA, boltB, magOut, magIn, boltRelease;
    private final int impactFlesh, impactArmor, impactConcrete, impactMetal, hitmarker, killConfirm;
    private final int click, foley, bandage, slide, pulse, extract;

    private final MediaPlayer wind, rain, score, breath, room;
    private final float[] lastBedGain = new float[5];
    private boolean roomPlaying;
    private int last = 0;
    private float geiger;
    private boolean breathing;
    private boolean paused;
    private boolean closed;
    private boolean reloading;
    private boolean magOutPlayed, magInPlayed, boltPlayed;
    private float lastProgress;

    RaidSound(Context context, Settings settings) {
        this.settings = settings;
        AudioAttributes attr = new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_GAME)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build();
        pool = new SoundPool.Builder().setMaxStreams(24).setAudioAttributes(attr).build();

        shot = loadGroup(context, "Shot", 3);
        shotSoft = loadGroup(context, "ShotSoft", 2);
        shotRoom = loadGroup(context, "ShotRoom", 2);
        shotFar = loadGroup(context, "ShotFar", 3);
        footConcrete = loadGroup(context, "FootConcrete", 2);
        footGravel = loadGroup(context, "FootGravel", 2);
        footMetal = loadGroup(context, "FootMetal", 2);
        footMud = loadGroup(context, "FootMud", 2);
        cloth = loadGroup(context, "Cloth", 2);
        tail = load(context, "ShotTail");
        tailRoom = load(context, "ShotTailRoom");
        shellA = load(context, "Shell1");
        shellB = load(context, "Shell2");
        boltA = load(context, "Bolt1");
        boltB = load(context, "Bolt2");
        magOut = load(context, "MagOut");
        magIn = load(context, "MagIn");
        boltRelease = load(context, "BoltRelease");
        impactFlesh = load(context, "ImpactFlesh");
        impactArmor = load(context, "ImpactArmor");
        impactConcrete = load(context, "ImpactConcrete");
        impactMetal = load(context, "ImpactMetal");
        hitmarker = load(context, "Hitmarker");
        killConfirm = load(context, "KillConfirm");
        click = load(context, "Click");
        foley = load(context, "Foley");
        bandage = load(context, "Bandage");
        slide = load(context, "Slide");
        pulse = load(context, "Pulse");
        extract = load(context, "Extract");

        wind = loop(context, "Wind");
        rain = loop(context, "Rain");
        score = loop(context, "Score");
        breath = loop(context, "Breath");
        room = loop(context, "RoomTone");
    }

    private int load(Context context, String name) {
        Integer cached = samples.get(name);
        if (cached != null) return cached;
        try (AssetFileDescriptor fd = context.getAssets().openFd("audio/" + name + ".wav")) {
            int id = pool.load(fd, 1);
            samples.put(name, id);
            return id;
        } catch (IOException ignored) {
            samples.put(name, 0);
            return 0;
        }
    }

    private int[] loadGroup(Context context, String prefix, int count) {
        int[] out = new int[count];
        for (int i = 0; i < count; i++) out[i] = load(context, prefix + (i + 1));
        return out;
    }

    private MediaPlayer loop(Context context, String name) {
        try (AssetFileDescriptor fd = context.getAssets().openFd("audio/" + name + ".wav")) {
            MediaPlayer player = new MediaPlayer();
            player.setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_GAME).build());
            player.setDataSource(fd.getFileDescriptor(), fd.getStartOffset(), fd.getLength());
            player.setLooping(true);
            player.prepare();
            return player;
        } catch (IOException | RuntimeException ignored) {
            return null;
        }
    }

    private static int pick(int[] group) {
        if (group == null || group.length == 0) return 0;
        for (int i = 0; i < group.length; i++) if (group[i] != 0) return group[i];
        return 0;
    }

    private int pick(int[] group, int index) {
        if (group == null || group.length == 0) return 0;
        int id = group[Math.floorMod(index, group.length)];
        if (id != 0) return id;
        for (int candidate : group) if (candidate != 0) return candidate;
        return 0;
    }

    private void play(int sample, float volume, float rate) {
        if (sample == 0 || paused || closed) return;
        float v = Math.min(1f, Math.max(0f, volume));
        if (v <= .001f) return;
        float r = Math.min(2f, Math.max(.5f, rate));
        pool.play(sample, v, v, 1, 0, r);
    }

    /** Schedule a layer without blocking the audio thread. */
    private void schedule(int sample, long delayMs, float volume, float rate) {
        if (sample == 0 || closed) return;
        handler.postDelayed(() -> play(sample, volume, rate), delayMs);
    }

    private float sfx(float gain) {
        return Math.min(1f, Math.max(0f, gain)) * settings.sfx * settings.master;
    }

    private static float clamp(float value, float low, float high) {
        return Math.max(low, Math.min(high, value));
    }

    synchronized void observe(float[] f) {
        if (closed || paused) return;
        int seq = (int) f[47], cue = (int) f[48];
        boolean indoors = f[Core.SHELTERED] > .5f;
        if (seq != last && cue > 0) {
            float gain = Math.min(.90f, Math.max(0f, f[49]));
            cue(cue, f, seq, gain, indoors);
        }
        last = seq;
        updateReload(f);
        updateBeds(f, indoors);
        updateGeiger(f);
    }

    private void cue(int cue, float[] f, int seq, float gain, boolean indoors) {
        int weapon = Math.floorMod((int) f[Core.WEAPON], 3);
        boolean automatic = f[Core.HAS_AUTO] > .5f;
        switch (cue) {
            case 1:
                fire(false, weapon, automatic, gain, indoors);
                break;
            case 2:
                fire(true, weapon, automatic, gain, indoors);
                break;
            case 3:
                play(click, sfx(gain * .75f), .92f + random.nextFloat() * .16f);
                break;
            case 4:
                reloading = true; magOutPlayed = magInPlayed = boltPlayed = false;
                lastProgress = 0f;   // a new reload must not compare against the previous 1.0
                play(foley, sfx(gain * .62f), .94f + random.nextFloat() * .12f);
                schedule(pick(cloth), 90, sfx(gain * .28f), 1.0f);
                break;
            case 5:
                footstep(f, gain, indoors, false);
                break;
            case 6:
                footstep(f, gain, indoors, true);
                break;
            case 7:
                play(bandage, sfx(gain * .8f), 1f);
                schedule(pick(cloth), 145, sfx(gain * .42f), 1.02f);
                break;
            case 8:
                // C++ fires this around 66% of a reload; the seating click and
                // the final bolt are already driven by reload progress. Only
                // use it for a non-reload action (e.g. weapon handling).
                if (!reloading) {
                    play(pick(random.nextBoolean() ? new int[]{boltA, boltB} : new int[]{boltRelease}),
                            sfx(gain * .70f), .96f + random.nextFloat() * .08f);
                }
                break;
            case 9:
                shotDistant(f, gain, indoors);
                break;
            case 10:
                play(pulse, sfx(gain * .30f), 1.4f + random.nextFloat() * .25f);
                break;
            case 11:
                play(extract, sfx(gain * .85f), 1f);
                break;
            case 12:
                hitFeedback(f, gain);
                break;
            default:
                break;
        }
    }

    private void fire(boolean suppressed, int weapon, boolean automatic, float gain, boolean indoors) {
        int main;
        if (suppressed) main = pick(shotSoft, random.nextInt(shotSoft.length));
        else if (indoors) main = pick(shotRoom, random.nextInt(shotRoom.length));
        else main = pick(shot, weapon + random.nextInt(shot.length));
        float rate = .96f + random.nextFloat() * .08f;
        play(main, sfx(gain), rate);

        // Layers read as one event but give the shot depth and distance.
        schedule(indoors ? tailRoom : tail, 55 + random.nextInt(35), sfx(gain * (suppressed ? .20f : .48f)), .96f);
        if (!suppressed) {
            schedule(random.nextBoolean() ? shellA : shellB, 210 + random.nextInt(110), sfx(gain * .22f), .94f + random.nextFloat() * .14f);
            schedule(automatic ? boltA : boltB, 35 + random.nextInt(25), sfx(gain * .16f), 1f);
        } else {
            schedule(click, 45, sfx(gain * .20f), 1.2f);
        }
        if (!indoors) {
            schedule(pick(shotFar), 135 + random.nextInt(90), sfx(gain * .16f), .94f + random.nextFloat() * .12f);
        }
    }

    private void shotDistant(float[] f, float gain, boolean indoors) {
        int sample = pick(shotFar, random.nextInt(shotFar.length));
        play(sample, sfx(gain), .90f + random.nextFloat() * .16f);
        schedule(indoors ? tailRoom : tail, 70, sfx(gain * .28f), .9f);
    }

    private void footstep(float[] f, float gain, boolean indoors, boolean metal) {
        int map = (int) f[Core.MAP];
        int[] group;
        if (indoors || metal) group = footMetal;
        else if (map == 1) group = random.nextInt(5) == 0 ? footGravel : footConcrete;
        else if (map == 2) group = random.nextBoolean() ? footMud : footConcrete;
        else group = footConcrete;
        boolean sprint = f[54] > .5f;
        boolean crouch = f[42] > .5f;
        float volume = gain * (sprint ? .62f : crouch ? .30f : .44f);
        play(pick(group, random.nextInt(group.length)), sfx(volume), .90f + random.nextFloat() * .20f);
        if (random.nextInt(5) == 0) schedule(pick(cloth), 25, sfx(volume * .26f), .96f + random.nextFloat() * .1f);
    }

    private void hitFeedback(float[] f, float gain) {
        float volume = sfx(gain * .85f);
        play(pick(random.nextBoolean() ? new int[]{hitmarker, hitmarker} : new int[]{impactFlesh, impactArmor}),
                volume, .94f + random.nextFloat() * .12f);
        if (f[Core.HIT_KILLED] > .5f) {
            schedule(killConfirm, 35, sfx(gain * .55f), 1f);
            schedule(impactFlesh, 12, sfx(gain * .35f), .9f);
        }
    }

    private void updateReload(float[] f) {
        float progress = f[8];
        if (!reloading) {
            lastProgress = progress;
            return;
        }
        if (progress + .001f < lastProgress) {
            reloading = false;
            lastProgress = progress;
            return;
        }
        if (!magOutPlayed && progress > .14f) {
            play(magOut, sfx(.48f), .96f);
            magOutPlayed = true;
        }
        if (!magInPlayed && progress > .55f) {
            play(magIn, sfx(.55f), .98f);
            magInPlayed = true;
        }
        if (!boltPlayed && progress > .88f) {
            play(boltRelease, sfx(.52f), 1f);
            schedule(pick(cloth), 60, sfx(.22f), 1.0f);
            boltPlayed = true;
        }
        if (progress <= .002f || progress >= .999f) {
            reloading = false;
        }
        lastProgress = progress;
    }

    private void updateBeds(float[] f, boolean indoors) {
        float amb = settings.ambient * settings.master;
        bedGain(0, wind, (f[0] == 1 ? .32f : .16f) * amb);
        bedGain(1, rain, f[27] * (indoors ? .06f : .31f) * amb);
        bedGain(2, score, (f[0] == 1 ? (f[26] < 110 ? .26f : .11f) : .21f) * settings.music * settings.master);
        float strain = Math.max(0f, .62f - f[19]) + (f[20] < .5f ? .18f : 0f);
        bedGain(3, breath, f[0] == 1 ? Math.min(.34f, strain * .5f) * settings.sfx * settings.master : 0f);
        if (breath != null && f[0] == 1 && strain > .10f && !breathing) { breath.start(); breathing = true; }
        else if (breath != null && (strain <= .10f || f[0] != 1) && breathing) { breath.pause(); breathing = false; }
        if (room != null) {
            float target = indoors && f[0] == 1 ? .20f * amb : 0f;
            bedGain(4, room, target);
            if (target > 0 && !roomPlaying) { room.start(); roomPlaying = true; }
            else if (target <= 0 && roomPlaying) { room.pause(); roomPlaying = false; }
        }
    }

    private void updateGeiger(float[] f) {
        float rad = f[55];
        if (rad > 8f) {
            geiger -= .04f;
            if (geiger <= 0f) {
                play(pulse, .18f * settings.sfx * settings.master, 1.6f);
                geiger = Math.max(.18f, 1.4f - rad / 100f);
            }
        } else geiger = 0f;
    }

    /** Short interface cues: 0 tap, 1 open/close, 2 error, 3 pick/drop. */
    synchronized void ui(int kind, float volume) {
        if (closed || paused) return;
        int sample = kind == 0 ? click : kind == 1 ? slide : kind == 2 ? hitmarker : pick(cloth);
        if (sample == 0) return;
        float v = Math.min(1f, .42f * volume) * (.5f + .5f * settings.sfx) * settings.master;
        pool.play(sample, v, v, 1, 0, kind == 1 ? 1.12f : kind == 2 ? .78f : 1f);
    }

    void applySettings() {
        float amb = settings.ambient * settings.master;
        bedGain(0, wind, .32f * amb);
        bedGain(1, rain, .31f * amb);
        bedGain(2, score, .21f * settings.music * settings.master);
        bedGain(3, breath, .2f * settings.sfx * settings.master);
    }

    private void bedGain(int slot, MediaPlayer player, float volume) {
        if (player == null) return;
        float v = Math.max(0f, Math.min(1f, volume));
        if (Math.abs(v - lastBedGain[slot]) < .01f) return;
        lastBedGain[slot] = v;
        player.setVolume(v, v);
    }

    private void gain(MediaPlayer player, float volume) {
        if (player != null) player.setVolume(Math.max(0f, Math.min(1f, volume)), Math.max(0f, Math.min(1f, volume)));
    }

    synchronized void pause() {
        if (closed) return;
        paused = true;
        handler.removeCallbacksAndMessages(null);
        pool.autoPause();
        for (MediaPlayer p : new MediaPlayer[]{wind, rain, score, breath, room}) if (p != null && p.isPlaying()) p.pause();
        breathing = false;
        roomPlaying = false;
    }

    synchronized void resume() {
        if (closed) return;
        paused = false;
        pool.autoResume();
        for (MediaPlayer p : new MediaPlayer[]{wind, rain, score}) if (p != null && !p.isPlaying()) { gain(p, .14f); p.start(); }
    }

    synchronized void close() {
        closed = true;
        handler.removeCallbacksAndMessages(null);
        pool.release();
        for (MediaPlayer p : new MediaPlayer[]{wind, rain, score, breath, room}) if (p != null) p.release();
    }
}
