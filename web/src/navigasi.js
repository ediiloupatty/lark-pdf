// Kapsul mengikuti arah gulir, seperti bilah navigasi di app Android.
(() => {
  const kepala = document.querySelector(".kepala");
  if (!kepala) return;

  const bahasa = kepala.querySelector(".pilih-bahasa");
  const posisi = () => Math.max(0, Math.min(window.scrollY,
    Math.max(0, document.documentElement.scrollHeight - window.innerHeight)));
  let sebelumnya = posisi();
  let jarak = 0;
  let bingkai = 0;

  const ulang = () => {
    sebelumnya = posisi();
    jarak = 0;
  };
  const penuh = () => {
    kepala.classList.remove("kecil");
    ulang();
  };
  const fokusKeyboard = () => kepala.querySelector(":focus-visible") !== null;

  const perbarui = () => {
    bingkai = 0;
    const kini = posisi();
    const selisih = kini - sebelumnya;
    sebelumnya = kini;

    // Menu terbuka dan fokus keyboard tidak ikut menyusut saat sedang dipakai.
    if (kini <= 24 || bahasa?.open || fokusKeyboard()) {
      kepala.classList.remove("kecil");
      jarak = 0;
      return;
    }
    if (!selisih) return;
    if (jarak * selisih < 0) jarak = 0;
    jarak = Math.max(-24, Math.min(24, jarak + selisih));
    if (jarak >= 24 && kini > 64) kepala.classList.add("kecil");
    if (jarak <= -24) kepala.classList.remove("kecil");
  };

  window.addEventListener("scroll", () => {
    if (!bingkai) bingkai = requestAnimationFrame(perbarui);
  }, { passive: true });
  window.addEventListener("resize", penuh, { passive: true });
  window.addEventListener("pageshow", penuh);
  kepala.addEventListener("focusin", () => {
    if (fokusKeyboard()) penuh();
  });
  kepala.addEventListener("focusout", ulang);
  bahasa?.addEventListener("toggle", () => {
    if (bahasa.open) penuh();
    else ulang();
  });

  penuh();
})();
