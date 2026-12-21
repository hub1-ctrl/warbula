/* Dijalankan sebelum skrip buku. WebView Android tidak punya Web Share dan Web Speech,
   jadi keduanya diteruskan ke Android lewat window.WarbulaApk (lihat MainActivity.java). */
(function () {
  if (window.top !== window || !window.WarbulaApk) return;
  const kirim = pesan => window.WarbulaApk.postMessage(JSON.stringify(pesan));

  const keBase64 = berkas =>
    new Promise((selesai, gagal) => {
      const pembaca = new FileReader();
      pembaca.onload = () => selesai(pembaca.result.split(',')[1]);
      pembaca.onerror = () => gagal(pembaca.error);
      pembaca.readAsDataURL(berkas);
    });
  navigator.canShare = () => true;
  navigator.share = async data => {
    const berkas = data.files && data.files[0];
    kirim({
      jenis: 'bagikan',
      teks: [data.text, data.url].filter(Boolean).join('\n'),
      gambar: berkas ? await keBase64(berkas) : ''
    });
  };

  if ('speechSynthesis' in window) return;
  const antre = new Map();
  let nomor = 0;
  window.SpeechSynthesisUtterance = function (teks) {
    this.text = teks;
    this.rate = 1;
  };
  Object.defineProperty(window, 'speechSynthesis', {
    value: {
      getVoices: () => [],
      speak(ucapan) {
        const id = String(++nomor);
        antre.set(id, ucapan);
        kirim({ jenis: 'ucap', id, teks: ucapan.text, laju: ucapan.rate });
      },
      cancel() {
        antre.clear();
        kirim({ jenis: 'diam' });
      }
    }
  });
  window.WarbulaApk.onmessage = e => {
    const { id, galat } = JSON.parse(e.data);
    const ucapan = antre.get(id);
    if (!ucapan) return;
    antre.delete(id);
    if (galat) ucapan.onerror?.({ error: 'synthesis-failed' });
    else ucapan.onend?.();
  };
})();
