# Installera Toyota & Lexus Widget på iPhone (från scratch via GitHub)

Den här guiden visar hur vem som helst installerar **Toyota & Lexus Widget** på iPhone (iOS 17+) helt gratis (**0 kr/år**, inget Apple Developer-konto krävs) direkt från **GitHub**.

*(Obs: Apple tog bort LocalDevVPN från App Store i december 2026 och den gamla AltStore PAL-länken är nedlagd. Därför finns nedan de **två fungerande metoderna** som inte kräver LocalDevVPN!)*

---

## Metod 1 (Rekommenderas — ingen dator efter setup): SideStore + WireGuard

Du behöver bara låna en dator (Windows, Mac eller Linux) **en enda gång** i ~10 minuter. Efteråt förnyar iPhone allt helt själv på Wi-Fi.

### 1. På din iPhone — Installera WireGuard (från vanliga App Store)
1. Öppna **App Store** och installera gratisappen **[WireGuard](https://apps.apple.com/app/wireguard/id1441195209)**.
2. Öppna denna länk i **Safari** på iPhone och spara filen i *Filer*:
   `https://github.com/SideStore/SideStore/releases/download/0.3.1/SideStore.conf`
3. Öppna **WireGuard** → tryck **`+`** (uppe till höger) → välj **Create from file or archive** → välj `SideStore.conf`.
4. Tryck **Allow / Tillåt** när iOS frågar om VPN-konfiguration och ange din kod. *(Skickar ingen trafik externt — pekar enbart lokalt på `127.0.0.1` i din iPhone.)*

### 2. På din dator (en enda gång via USB)
1. **Endast Windows:** Installera **iTunes** från [apple.com/itunes](https://www.apple.com/itunes/) *(välj vanliga 64-bitars Windows-versionen från Apple — inte Microsoft Store-versionen)*.
2. Installera **iloader** enligt den officiella guiden på [docs.sidestore.io/docs/installation/install](https://docs.sidestore.io/docs/installation/install) *(Windows, Mac eller Linux)*.
3. Koppla in iPhone med USB-kabel (tryck **Lita på** på mobilen och slå in din kod).
4. Öppna **iloader** på datorn:
   - Logga in med ditt vanliga gratis Apple-ID *(skiftlägeskänsligt!)*.
   - Välj din iPhone i listan.
   - Välj **Install SideStore (Nightly / 0.7+)** *(viktigt! Version 0.7+ har inbyggd WireGuard EM Proxy-server)*.

### 3. Aktivera SideStore + WireGuard på iPhone
1. Öppna **Inställningar → Allmänt → VPN och enhetshantering** → tryck på ditt Apple-ID under *Utvecklarapp* → välj **Lita på**.
2. Gå till **Inställningar → Integritet och säkerhet** → längst ner: slå på **Utvecklarläge (Developer Mode)** → bekräfta så mobilen startar om.
3. Öppna **SideStore** → gå till **Settings → Advanced / User Customizations → EM Proxy & WireGuard** → slå på **EM Proxy WireGuard server** → tryck **Restart Now**.
4. Öppna **WireGuard** och slå på tunneln **`SideStore`**.
5. Öppna **SideStore** igen → logga in med **samma** Apple-ID → gå till **My Apps** → tryck på **`7 DAYS`** bredvid *SideStore* för att slutföra första signeringen *(tryck Yes / Refresh Now om den frågar om certifikat)*.
6. **Dra ur USB-kabeln — du behöver inte datorn längre!**

### 4. Lägg till appkällan (Source) & installera Toyota & Lexus Widget (1-klicks-uppdatering!)
1. Kontrollera att **`SideStore`**-tunneln i **WireGuard** är påslagen och att du är på Wi-Fi.
2. Öppna **SideStore** → gå till fliken **Sources** → tryck **`+`** (uppe till höger) och klistra in denna adress:
   ```text
   https://raw.githubusercontent.com/Etangberg/toyota-lexus-widgets/main/source.json
   ```
3. Öppna källan **Toyota & Lexus Widgets** → tryck **FREE / Install** på **Toyota & Lexus**.
   *(Alternativt kan du fortfarande ladda ner `.ipa`-filen manuellt från `https://github.com/Etangberg/toyota-lexus-widgets/releases/latest` och välja `+` under My Apps.)*
4. **MYCKET VIKTIGT när frågan om App Extensions dyker upp:**
   - Välj **"Keep App Extensions (Register App ID for Each Extension)"**!
   - Då aktiveras App Groups automatiskt så att hemskärmswidgetarna delar inloggning med appen.
   - *(Gratis Apple-ID tillåter 3 appar samtidigt, vilket passar exakt: 1. SideStore, 2. Toyota & Lexus-appen, 3. Widget Extension.)*

### 5. Helautomatisk 7-dagars förnyelse (Apple Genvägar)
1. Öppna Apples app **Genvägar (Shortcuts)** → fliken **Automatisering** → **`+`**.
2. Välj **Tid på dagen** → t.ex. **04:00**, **Varje dag**, välj **Kör omedelbart** och stäng av *Meddela vid körning*.
3. Lägg till dessa åtgärder i ordning:
   1. **Ställ in VPN** → *Anslut* → **`SideStore`** (WireGuard)
   2. **Vänta → 3 sekunder**
   3. **SideStore → Refresh All Apps**
   4. *(Valfritt)* **Ställ in VPN** → *Koppla från* → **`SideStore`**

---

## Metod 2 (Alternativ helt utan VPN): AltStore Classic över hemma-Wi-Fi

Om du har en PC eller Mac hemma som ändå brukar vara igång ibland på samma Wi-Fi slipper du VPN-app helt:
1. Installera **AltServer** från [altstore.io](https://altstore.io) på din Windows-PC *(+ iTunes & iCloud från apple.com)* eller Mac.
2. Koppla in iPhone med USB-kabel en gång → aktivera **Wi-Fi-synk** i iTunes/Finder → klicka **Install AltStore** i AltServer.
3. På iPhone: **Lita på** profilen + slå på **Utvecklarläge (Developer Mode)** → dra ur kabeln.
4. Öppna **AltStore → Sources → `+`** och klistra in:
   `https://raw.githubusercontent.com/Etangberg/toyota-lexus-widgets/main/source.json`
   → installera **Toyota & Lexus** och välj **Keep App Extensions**!
5. AltStore förnyar sedan automatiskt appen i bakgrunden så fort din iPhone och datorn är på samma hemma-Wi-Fi.

---

## Logga in & lägg till widgetar på hemskärmen

1. Öppna **Toyota & Lexus**-appen → fliken **Konto** → logga in med ditt **MyToyota**- eller **Lexus Link+ Europa**-konto.
2. Appen känner automatiskt av om bilen är **Lexus** eller **Toyota** och byter tema, färger och appikon.
3. På iPhones hemskärm: håll inne på tom yta → tryck **`+`** → sök **Toyota & Lexus** → välj:
   - **Small:** Bilklimat (1-tryck + bilnamn & status)
   - **Medium:** Klimat & Hazard (2 knappar)
   - **Medium 4×:** Klimat, Hazard, Lås, Lås upp + Uppdatera

---

## Uppdateringar i framtiden (ingen dator behövs!)
- **Om Toyota/Lexus ändrar EU API-versionen:** Öppna vår app → **Konto → Kolla EU API-version** → tryck **Använd API-header** (1 klick, ingen ominstallation!).
- **När en ny appversion släpps:** Öppna bara **SideStore** (eller **AltStore**) → tryck på **Update** direkt vid **Toyota & Lexus**! All inloggning, bilnamn och widgetar sparas automatiskt.
