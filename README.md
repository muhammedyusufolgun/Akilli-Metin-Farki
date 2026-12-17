# Akıllı Metin Farkı — Akıllı Metin Fark Renklendir

Türkçe, çevrimdışı çalışan Android metin karşılaştırma aracı. Android 8.0 (API 26) ve üzeri.

## 1.3
- Beyaz zemin, ince mavi çerçeveli belge ve ortalanmış Metin / Fark yazılı uygulama simgesi.
- Önceki karşılaştırma ve raporlama işlevleri korunmuştur.

## 1.2
- Varsayılan Tamamı modu dört düzeyi (kelime, karakter, cümle, satır) birlikte hesaplar.
- Sonuç ekranında düzeyler arasında geçiş, ayrı benzerlik ve fark blokları.
- Tamamı modunda PDF ve Word dört bölüm, Excel dört ayrı çalışma sayfası içerir.

## 1.1
- Beyaz kalın yazılı, siyah oval köşeli ve ortalanmış başlık.
- Geçmiş ve geçmişe kaydet kontrolleri kaldırıldı; dışa aktarma tam genişlikte.
- Seçili karşılaştırma görünümü mavi arka planla belirgin.

## Kullanım
1. Orijinal ve yeni metin alanlarına yazın/yapıştırın veya TXT, DOCX, metin tabanlı PDF seçin.
2. Varsayılan Tamamı seçeneği dört düzeyi birlikte analiz eder. İsterseniz yalnızca kelime, karakter (Unicode kod noktası), cümle veya satır düzeyini seçin. İsteğe bağlı olarak Türkçe büyük/küçük harf, boşluk ve noktalamayı yok sayın.
3. Anlık analiz açıkken otomatik karşılaştırılır; ayrıca Karşılaştır düğmesi kullanılabilir. Birleştirilmiş/yan yana görünüm ve farklar arasında gezinme vardır.
4. Kırmızı: silinen; yeşil: eklenen; sarı: değiştirilen; mavi: taşınan bloklar; gri: aynı.
5. Raporu PDF, DOCX veya XLSX olarak cihazınızda seçtiğiniz konuma kaydedin.

## Analiz ve sınırlar
- Benzerlik, eşleşen normalize edilmiş karakterlerin iki metnin toplam normalize edilmiş uzunluğuna göre Dice oranıdır. Aynı metin %100.
- Fark sayıları ardışık blok sayılarıdır; taşınan blokların kaynak ve hedef uçları ayrı sayılır. Taşıma tespiti, yalnızca birer kez silinen ve eklenen aynı bütün bloklarda yapılır.
- Büyük girdiler için bellek sınırlı eşleştirme kullanılır ve yaklaşık analiz uyarısı gösterilir; 250.000 karakter/metin. Dosya sınırı 20 MiB, DOCX XML girdisi 8 MiB, PDF 500 sayfa.
- Eski ikili .doc ve görüntü tabanlı PDF/OCR desteklenmez; DOCX'ten ana belge metni alınır. TXT için UTF-8, BOM'lu UTF-16 ve Windows-1254 desteklenir.
- Metinleri görüntüleyip karşılaştırır; orijinal Word/PDF biçimlendirmesini eşleştirmez.

## Güvenlik
INTERNET veya dosya depolama izni yoktur. Android belge seçici üzerinden yalnızca seçilen dosyalara erişir. Otomatik kayıt, analitik ve sunucu yoktur. 1.1 sürümünde geçmiş arayüzü ve yeni geçmiş kaydı kaldırıldı. Önceki sürümden kalan şifreli geçmiş kayıtları uygulama tarafından değiştirilmez veya otomatik silinmez. Yedekleme ve ekran yakalama kapalıdır. Dışarı aktarılan belgeler şifreli değildir; kaydedilen konumu kullanıcı yönetir. Klavye ve dosya sağlayıcılarının bağımsız davranışları uygulamanın kontrolünde değildir.

## Derleme
JDK 17, Android SDK 35, Gradle 8.10.2 ile:
```
gradle testDebugUnitTest assembleDebug
```
GitHub Actions, testleri çalıştırır, debug imzalı APK ve SHA-256 özeti üretir. Her başarılı ana dal derlemesinde indirilebilir GitHub Release oluşturmayı dener. Üretim dağıtımı için sabit güvenli imzalama anahtarı kullanılması gerekir; farklı debug anahtarlarıyla üretilen sürümler doğrudan birbirinin üzerine kurulamayabilir.

## Lisans ve bağımlılıklar
Android PDF metin çıkarma için PdfBox-Android (Apache 2.0) kullanılır. Rapor üretimi yerel yapılır.
