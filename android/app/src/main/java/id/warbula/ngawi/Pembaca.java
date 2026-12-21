package id.warbula.ngawi;

import android.content.Context;
import android.os.Bundle;
import android.speech.tts.TextToSpeech;
import android.speech.tts.UtteranceProgressListener;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Pembaca teks (tombol Dengarkan) memakai mesin suara bawaan perangkat, berbahasa Indonesia. */
final class Pembaca {
    interface Pendengar {
        /** Bisa dipanggil dari thread mana pun. */
        void selesai(String id, boolean galat);
    }

    private enum Keadaan { MENYIAPKAN, SIAP, GAGAL }

    private final Pendengar pendengar;
    private final TextToSpeech mesin;
    private final List<Runnable> tertunda = new ArrayList<>();
    private Keadaan keadaan = Keadaan.MENYIAPKAN;

    Pembaca(Context konteks, Pendengar pendengar) {
        this.pendengar = pendengar;
        mesin = new TextToSpeech(konteks, this::saatSiap);
    }

    private synchronized void saatSiap(int status) {
        boolean bisa = status == TextToSpeech.SUCCESS
            && mesin.setLanguage(new Locale("id", "ID")) >= TextToSpeech.LANG_AVAILABLE;
        keadaan = bisa ? Keadaan.SIAP : Keadaan.GAGAL;
        if (bisa) {
            mesin.setOnUtteranceProgressListener(new UtteranceProgressListener() {
                @Override public void onStart(String id) { }
                @Override public void onDone(String id) { pendengar.selesai(id, false); }
                @Override public void onError(String id) { pendengar.selesai(id, true); }
            });
        }
        tertunda.forEach(Runnable::run);
        tertunda.clear();
    }

    synchronized void ucap(String id, String teks, float laju) {
        if (keadaan == Keadaan.MENYIAPKAN) {
            tertunda.add(() -> ucap(id, teks, laju));
            return;
        }
        if (keadaan == Keadaan.GAGAL) {
            pendengar.selesai(id, true);
            return;
        }
        mesin.setSpeechRate(laju);
        if (mesin.speak(teks, TextToSpeech.QUEUE_ADD, new Bundle(), id) != TextToSpeech.SUCCESS) {
            pendengar.selesai(id, true);
        }
    }

    synchronized void diam() {
        tertunda.clear();
        if (keadaan == Keadaan.SIAP) mesin.stop();
    }

    void tutup() {
        mesin.shutdown();
    }
}
