# X-T5 Android Tether Uygulaması: Geliştirme Prompt’u

Aşağıdaki metnin tamamını kodlama aracına yapıştır.

## Rol ve hedef

Deneyimli bir Android geliştiricisisin ve USB/PTP protokolünü biliyorsun. Android telefona USB-C ile bağlanan Fujifilm X-T5 için bir uygulama geliştir. İki temel özellik var:

1. Makinede deklanşöre basılınca fotoğraf anında telefonda görünsün.
2. Telefonda makinenin canlı görüntüsü (live view) izlenebilsin.

Uzaktan deklanşör, ayar değiştirme, Wi-Fi/Bluetooth ve RAW geliştirme kapsam dışı. Ben .NET ve Vue tarafında deneyimli bir geliştiriciyim; Android’e özgü kararları kısaca açıkla. Arayüz Türkçe olsun.

## Teknoloji

- Kotlin, Jetpack Compose, coroutines/Flow, minSdk 30.
- Android USB Host API (UsbManager, PTP/Still Image arayüzü, bulk ve interrupt uçları). NDK veya libgphoto2 derleme kullanma.
- Bağlantı foreground service içinde yaşasın.
- Katmanlar: USB taşıma, PTP paketleme, Fuji oturumu, fotoğraf deposu, arayüz. PTP katmanı Android’den bağımsız ve test edilebilir olsun.

## Makine tarafı

- Bağlantı modu: USB TETHER SHOOTING AUTO.
- USB güç/iletişim: güç kapalı, iletişim açık (veya otomatik). Otomatik kapanma devre dışı.
- USB üretici kimliği 0x04CB. X-T5 için tether modunda 0x02FC bildirilmiş; cihazda doğrula.

## Protokol notları

Bunlar topluluk çalışmalarından derlendi, resmi belge değil. Her birini gerçek cihazda logla doğrula.

- Canlı görüntü: InitiateOpenCapture (0x101C, parametreler 0,0) bir kez çağrılır. Her kare için 0x80000001 nesnesine GetObjectInfo (0x1008), GetObject (0x1009), DeleteObject (0x100B) uygulanır. Nesne düz JPEG’dir. Kapatırken TerminateOpenCapture (0x1018), açan işlemin transaction ID’siyle çağrılır.
- Yeni çekimler: GetObjectHandles (0x1007) ile yoklama yap. Fuji olay özelliği 0xD212’yi ayrıca araştır.
- Kontrol önceliği 0xD207: 1 makine, 2 USB. Deklanşör makinede çalışmaya devam etmeli; canlı görüntü için önceliği gereksiz yere alma.
- Tek bir PTP komut kuyruğu olsun. İşlemler asla iç içe geçmesin. Fotoğraf indirmesi canlı görüntü karesinden öncelikli olsun.

## Veri güvenliği

- Makinedeki bir çekim nesnesini ancak dosya telefona tam yazıldıktan, boyutu doğrulandıktan ve diske senkronlandıktan sonra sil.
- Hafıza kartındaki dosyaları hiçbir zaman silme. Canlı görüntü nesnesi (0x80000001) dışında belirsiz hiçbir nesneyi silme.
- Kablo çekilirse yarım dosya galeriye düşmesin.

## Ekranlar

- Canlı izleme: tam ekran, yatay ve dikey, bağlantı durumu ve FPS göstergesi.
- Son çekim: yeni fotoğraf gelince otomatik göster, çift dokunma ve iki parmakla yakınlaştır, sonra canlıya dön.
- Galeri: küçük resim şeridi. JPEG ve RAF’ı MediaStore’a kaydet; RAF için gömülü JPEG’i göster.
- Bağlı değilken makine ayarlarını anlatan kısa yönlendirme.

## Aşamalar

Her aşamanın sonunda dur, benden gerçek cihaz testi ve log iste.

1. Keşif: USB izni, OpenSession, GetDeviceInfo. Desteklenen işlem ve özellik kodlarını paylaşılabilir bir log dosyasına yaz.
2. Anlık görüntüleme: önce yalnızca JPEG, sonra RAF ve RAW+JPEG.
3. Canlı görüntü.
4. İkisi birlikte: canlı izlerken çekim yap, indir, canlı görüntüye kendiliğinden dön.
5. Dayanıklılık: kablo çekme, makinenin uyuması, DeviceBusy (0x2019), AccessDenied (0x200F), arka plana geçiş, yeniden bağlanma.

## Kabul ölçütleri

- 50 ardışık JPEG çekimi kayıpsız gelir.
- Canlı görüntü 10 dakika kesintisiz çalışır; ölçülen FPS ve gecikme raporlanır.
- Canlı görüntü açıkken deklanşöre basmak uygulamayı kilitlemez.
- Kablo çekip takınca uygulamayı yeniden başlatmadan bağlanır.
- PTP ayrıştırma ve indirme kuyruğu sahte bir kamera ile birim testli.

## Referanslar

- github.com/az7852/xt5-tether: MIT lisanslı Android uygulaması, X-T5 anlık aktarım. Canlı görüntüsü yok. İyi bir başlangıç noktası.
- github.com/brendan-mistly/tetherview: USB tether modunda canlı görüntü akışı (iOS).
- github.com/mikefsq/ptp: MIT lisanslı, X-T5 üzerinde denenmiş canlı görüntü dizisi.
- github.com/gphoto/libgphoto2 (camlibs/ptp2): yalnızca protokol referansı. LGPL olduğu için kod kopyalama.

Kod almadan önce her deponun lisansını kontrol et ve gerekli atıfları ekle.
