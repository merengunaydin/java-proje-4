# Campus Food Sharing System

Kampüs kafeteryalarında artan yemeğin çöpe gitmeden öğrencilerle paylaşılmasını sağlayan bir masaüstü uygulaması. BİL/CSE343 Nesneye Yönelik Programlama dönem projesidir (konu 4).

- **Kafeterya personeli** artan yemeği porsiyon sayısı ve son kullanma saatiyle yayınlar, öğrenci gelince rezervasyonu teslim eder.
- **Öğrenciler** mevcut yemekleri canlı olarak görür, rezerve eder ve kafeteryada göstereceği bir teslim kodu alır.
- Her rezervasyon ve iptalde kalan porsiyonlar bütün ekranlarda anında güncellenir. Son kullanma saati geçen yemekler otomatik olarak kaldırılır.
- Kampüste toplam ne kadar yemeğin paylaşıldığı (porsiyon, kg ve önlenen CO₂e) grafiklerle gösterilir.

![Öğrenci ekranı: mevcut yemekler ve canlı bildirimler](docs/screenshots/2-student-available.png)

Uygulama bir **sunucu** ve istediğiniz sayıda **istemciden** oluşur. Sunucu verileri saklar ve değişiklikleri bütün bağlı istemcilere anında iletir. İstemciler aynı bilgisayarda ya da aynı ağdaki farklı bilgisayarlarda çalışabilir.

## Kullanılan teknolojiler

| Konu | Projedeki karşılığı |
|---|---|
| Nesneye yönelik tasarım | `User` soyut sınıfı → `Student`, `CafeteriaStaff`; `Reservable` interface'i → `FoodItem`; özel exception hiyerarşisi; soyut `BaseView` / `DashboardView` |
| Arayüz | JavaFX 21: giriş, kayıt, öğrenci paneli (3 sekme), personel paneli (4 sekme), istatistik grafikleri |
| Ağ | TCP soketleriyle istemci-sunucu; sunucu bütün istemcilere canlı olay gönderir (push) |
| Çoklu thread | İstemci başına okuyucu ve yazıcı thread'i, zamanlanmış son kullanma kontrolü, istemcide arka plan thread'leri, eşzamanlı rezervasyonlar için her yemeğe ayrı kilit |
| Veri saklama | SQLite (JDBC), transaction kullanımı |
| Test | JUnit 5, 67 test (model, servis, eşzamanlılık, gerçek soketlerle entegrasyon) |

Mimari, UML sınıf diyagramı ve thread modeli [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md) dosyasında. Ekran görüntüleri [docs/screenshots/](docs/screenshots/) klasöründe.

## 1. Gereksinim: JDK 17 veya üstü

Projeyi derlemek için bir **JDK** gerekir (yalnızca JRE yetmez, `javac` de olmalı). Sürüm 17 ya da daha yeni olmalı; 21 önerilir. Bunun dışında hiçbir şey kurmanız gerekmez:

- Maven'ı proje kendi `mvnw` betiğiyle getirir.
- JavaFX ve SQLite ilk derlemede otomatik indirilir. Bu yüzden ilk derlemede internet bağlantısı gerekir.

### Windows

1. [adoptium.net](https://adoptium.net/) adresinden **Temurin 21 (JDK)** `.msi` kurulum dosyasını indirip kurun. Kurulumda **"Set JAVA_HOME variable"** seçeneğini işaretleyin.
   Alternatif olarak PowerShell'de: `winget install EclipseAdoptium.Temurin.21.JDK`
2. Yeni bir PowerShell penceresi açıp kontrol edin:
   ```powershell
   java -version
   javac -version
   ```

### macOS

1. [Homebrew](https://brew.sh/) varsa:
   ```bash
   brew install --cask temurin@21
   ```
   Yoksa [adoptium.net](https://adoptium.net/) adresinden `.pkg` dosyasını indirip kurun. Apple Silicon (M1/M2/M3/M4) için **aarch64**, Intel Mac için **x64** sürümünü seçin.
2. Terminalde kontrol edin:
   ```bash
   java -version
   javac -version
   ```

### Linux

1. Dağıtımınızın paket yöneticisiyle kurun:
   ```bash
   # Ubuntu / Debian / Linux Mint
   sudo apt install openjdk-21-jdk

   # Fedora
   sudo dnf install java-21-openjdk-devel

   # Arch
   sudo pacman -S jdk21-openjdk
   ```
2. Kontrol edin:
   ```bash
   java -version
   javac -version
   ```

Bilgisayarda birden fazla Java sürümü varsa ya da `javac` bulunamıyorsa `JAVA_HOME` değişkenini JDK'ya yönlendirin. Örnek: `export JAVA_HOME=/usr/lib/jvm/java-21-openjdk`. Klasör adı dağıtıma göre değişir; `ls /usr/lib/jvm` ile bakabilirsiniz.

## 2. Projeyi çalıştırma

Proje klasöründe hazır betikler var. Betik ilk çalıştırmada projeyi derleyip `target/campus-food.jar` dosyasını oluşturur. Bu birkaç dakika sürebilir; sonraki açılışlar hızlıdır.

Önce **sunucuyu** (tek bir tane), sonra istediğiniz kadar **istemciyi** ayrı terminal pencerelerinde başlatın.

### Windows

PowerShell ya da Komut İstemi'nde proje klasörüne gidin:

```powershell
.\run-server.bat          # 1) sunucu
.\run-client.bat          # 2) istemci (her pencere için yeniden çalıştırın)
.\run-simulation.bat --clients 50 --portions 20   # 3) isteğe bağlı: yük testi
```

`.bat` dosyalarına Dosya Gezgini'nde çift tıklayarak da başlatabilirsiniz. Sunucu ilk açıldığında Windows Güvenlik Duvarı izin isteyebilir. Başka bilgisayarlardan bağlanılacaksa **"Erişime izin ver"** deyin.

### macOS ve Linux

Terminalde proje klasörüne gidin:

```bash
./run-server.sh           # 1) sunucu
./run-client.sh           # 2) istemci (her pencere için yeniden çalıştırın)
./run-simulation.sh --clients 50 --portions 20    # 3) isteğe bağlı: yük testi
```

`permission denied` hatası alırsanız (örneğin proje zip olarak indirildiyse) betiklere çalıştırma izni verin:

```bash
chmod +x mvnw run-*.sh
```

### İlk deneme

1. Sunucuyu ve **iki istemciyi** yan yana açın. Birinde `mainstaff`, diğerinde `student1` ile giriş yapın (şifreler aşağıda).
2. Personel *Add Food* sekmesinden yemek yayınlar. Yemek öğrencinin listesinde ve *Live updates* panelinde hemen görünür.
3. Öğrenci yemeği rezerve eder ve bir teslim kodu alır. Rezervasyon personelin *Reservations* sekmesine anında düşer. Personel kodu yazıp *Mark as collected* der.
4. *Statistics* sekmesindeki sayılar ve grafikler canlı olarak güncellenir.
5. Yük testi 50 istemciyle aynı anda 20 porsiyona saldırır. Tam 20 rezervasyon başarılı olur, hiçbir porsiyon iki kez verilmez.

### Demo hesapları

Veritabanı boşken ilk açılışta otomatik oluşturulur:

| Rol | Kullanıcı adı | Şifre | Kafeterya |
|---|---|---|---|
| Personel | `mainstaff` | `staff123` | Main Cafeteria |
| Personel | `engstaff` | `staff123` | Engineering Cafeteria |
| Öğrenci | `student1` | `student123` | |
| Öğrenci | `student2` | `student123` | |

- Uygulamadan yeni öğrenci hesabı açılabilir.
- Yeni personel hesabı için kayıt kodu gerekir: `STAFF-2026`.
- Veriler proje klasöründeki `campusfood.db` dosyasında saklanır. Sıfırdan başlamak için sunucuyu durdurup bu dosyayı silin.

## 3. Farklı bilgisayarlardan bağlanma

Bütün bilgisayarlar aynı ağda olmalı (ör. aynı Wi-Fi).

1. Sunucuyu bir bilgisayarda başlatın ve o bilgisayarın IP adresini öğrenin:
   - Windows: `ipconfig` (IPv4 Address satırı)
   - macOS: `ipconfig getifaddr en0`
   - Linux: `hostname -I`
2. Sunucu bilgisayarında **5555 numaralı TCP portuna** gelen bağlantılara izin verin:
   - Windows: sunucu ilk açıldığında çıkan güvenlik duvarı penceresinde izin verin.
   - macOS: "gelen bağlantılara izin verilsin mi?" sorusuna izin verin.
   - Ubuntu: `sudo ufw allow 5555/tcp`
   - Fedora: `sudo firewall-cmd --add-port=5555/tcp`
3. Diğer bilgisayarlarda istemciyi açın. Giriş ekranındaki **Server settings** bölümüne sunucunun IP adresini yazın. Ya da istemciyi doğrudan adresle başlatın:
   ```bash
   ./run-client.sh --host 192.168.1.20        # Windows: .\run-client.bat --host 192.168.1.20
   ```

> **Önemli:** `campus-food.jar` içindeki JavaFX kütüphaneleri, jar'ın derlendiği işletim sistemine özeldir. Örneğin Linux'ta derlenen jar Windows'ta açılmaz. Jar dosyasını başka bilgisayara kopyalamak yerine projeyi her bilgisayarda betiklerle derleyin.

## 4. Komut satırı seçenekleri

| Komut | Seçenekler (varsayılan değerler) |
|---|---|
| `run-server` | `--port 5555`, `--db campusfood.db`, `--staff-code STAFF-2026` |
| `run-client` | `--host localhost`, `--port 5555` |
| `run-simulation` | `--clients 30`, `--portions 10`, `--host localhost`, `--port 5555`, `--staff mainstaff`, `--staff-password staff123` |

Seçenekler iki biçimde yazılabilir: `--port 5600` ya da `--port=5600`. Hatalı bir seçenek girilirse program bir hata mesajı ve kullanım bilgisi verir.

Sunucu penceresinde şu komutlar yazılabilir: `status` (bağlı istemci sayısı), `stats` (istatistikler), `quit` (sunucuyu kapatır).

## 5. Derleme, test ve geliştirme

Maven komutları macOS ve Linux'ta `./mvnw` ile, Windows'ta `.\mvnw.cmd` ile çalıştırılır:

```bash
./mvnw package                  # derler, 67 testi çalıştırır, target/campus-food.jar oluşturur
./mvnw package -DskipTests      # testsiz, daha hızlı derleme
./mvnw test                     # yalnızca testler
./mvnw compile exec:java        # sunucuyu jar olmadan başlatır
./mvnw javafx:run               # istemciyi jar olmadan başlatır
```

Betikler projeyi yalnızca jar dosyası yoksa derler. **Kodu değiştirdikten sonra** `./mvnw package -DskipTests` ile yeniden derleyin; yoksa eski sürüm çalışır.

Jar'ı betik olmadan da çalıştırabilirsiniz: `java -jar target/campus-food.jar server|client|simulate [seçenekler]`.

Proje IntelliJ IDEA, Eclipse ya da VS Code'da Maven projesi olarak doğrudan açılabilir (`pom.xml`).

## 6. Sık karşılaşılan sorunlar

| Belirti | Çözüm |
|---|---|
| `JAVA_HOME is not set` ya da `javac` bulunamadı | JDK kurulu değil ya da yalnızca JRE var. Bölüm 1'deki gibi JDK kurun veya `JAVA_HOME`'u JDK klasörüne yönlendirin. |
| `UnsupportedClassVersionError` | `PATH`'teki `java` 17'den eski. `java -version` ile kontrol edin; yeni JDK'yı `PATH`'te öne alın. |
| `permission denied: ./run-server.sh` | `chmod +x mvnw run-*.sh` |
| İstemci "Cannot reach the server … (connection refused, is the server running?)" diyor | Sunucu çalışmıyor, IP ya da port yanlış, ya da güvenlik duvarı bağlantıyı engelliyor (Bölüm 3). |
| Sunucu "port 5555 is already in use" diyor | Başka bir sunucu zaten açık. Onu `quit` ile kapatın ya da başka port seçin: `--port 5600`. İstemcide de aynı portu kullanın. |
| Kopyalanan jar başka bilgisayarda açılmıyor (JavaFX hatası) | Jar işletim sistemine özeldir. O bilgisayarda `target` klasörünü silip betiği yeniden çalıştırın. |
| Linux'ta pencere açılmıyor | İstemci bir masaüstü oturumu gerektirir. Ekranı olmayan bir sunucuda yalnızca `run-server.sh` çalıştırılabilir. WSL'de Windows 11'in WSLg özelliği gerekir. |

## Proje yapısı

```
src/main/java/com/campusfood/
├── model/        User, Student, CafeteriaStaff, FoodItem, Reservable, Reservation, SharingStats, enum'lar
├── exception/    CampusFoodException ve alt sınıfları
├── network/      Request, Response, ServerEvent, RequestType, EventType (ortak protokol)
├── server/       ServerMain, FoodServer, ClientHandler, FoodService, ExpirationMonitor, PasswordHasher
│   └── db/       DatabaseManager (SQLite)
├── client/       CampusFoodApp (JavaFX)
│   ├── net/      ServerConnection, FoodClient
│   └── view/     ekranlar ve paneller
├── tools/        LoadSimulator (yük testi)
├── CommandLineOptions.java   komut satırı seçenekleri
└── Launcher.java             tek jar için giriş noktası (server | client | simulate)
src/main/resources/           arayüz stil dosyası (CSS)
src/test/java/                JUnit 5 testleri
docs/                         mimari belgesi ve ekran görüntüleri
```
