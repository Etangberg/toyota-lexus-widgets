# Installera Toyota & Lexus Widget på iPhone (från scratch via GitHub)

Den här guiden visar hur vem som helst installerar **Toyota & Lexus Widget** på iPhone (iOS 17+) helt gratis (0 kr/år, inget Apple Developer-konto krävs) med hjälp av **SideStore** och **GitHub**. Du behöver bara låna en dator (Windows, Mac eller Linux) **en enda gång** i ca 10 minuter — därefter sköter iPhone allt helt själv på Wi-Fi.

---

## Del 1 — Förberedelser (en enda gång med dator)

### 1. På din iPhone — Installera lokal VPN (krävs för SideStore)
*(Apple tog bort LocalDevVPN från App Store i december 2026, men i Sverige/EU finns den fortsatt gratis och Apple-notariserad via **AltStore PAL**!)*

- **Alternativ A — Enklast i Sverige / EU (Rekommenderas): LocalDevVPN via AltStore PAL**
  1. Öppna **Safari** på iPhone → gå till [altstore.io](https://altstore.io) och installera gratisappen **AltStore PAL** *(officiell EU-appbutik under DMA — ingen dator behövs och tar ingen av dina 3 SideStore-platser)*.
  2. Öppna sedan den officiella länken i Safari på iPhone:
     `https://api.altstore.io/source/adp.se2crid.me?app=com.jkcoxson.LocalDevVPN`
  3. Öppna i **AltStore PAL** och installera **LocalDevVPN**.
  *(Den skickar ingen trafik ut på internet — bara en lokal loopback-tunnel på mobilen som SideStore använder för att signera appar utan dator.)*

- **Alternativ B — Via vanliga App Store (utan AltStore PAL): WireGuard**
  1. Installera gratisappen **WireGuard** från App Store.
  2. Hämta konfigfilen `SideStore.conf` från `https://github.com/SideStore/SideStore/releases/download/0.3.1/SideStore.conf` → öppna **WireGuard** → `+` → *Create from file or archive* → välj `SideStore.conf`.
  3. *(I steg 2 nedan, välj **SideStore Nightly / 0.7+** i iloader och slå på **EM Proxy WireGuard server** under SideStore → Settings → User Customizations.)*

### 2. På din dator (Windows / Mac / Linux)
1. **Endast Windows:** Installera **iTunes** från [apple.com/itunes](https://www.apple.com/itunes/) *(välj vanliga 64-bitars Windows-versionen från Apple — inte Microsoft Store-versionen)*.
2. Ladda ner och installera **iloader** via den officiella guiden på [docs.sidestore.io/docs/installation/install](https://docs.sidestore.io/docs/installation/install) *(finns för Windows, Mac och Linux)*.
3. Koppla in din iPhone till datorn med USB-kabel (tryck **Lita på** på mobilen och ange din kod).
4. Öppna **iloader** på datorn:
   - Logga in med ditt vanliga gratis Apple-ID *(skiftlägeskänsligt!)*.
   - Välj din iPhone i listan.
   - Klicka **Install SideStore (Stable)** och vänta tills det står klart. *(iloader sköter både installationen och pairing-filen automatiskt!)*

### 3. Aktivera SideStore på din iPhone
1. Öppna **Inställningar → Allmänt → VPN och enhetshantering** → tryck på ditt Apple-ID under *Utvecklarapp* → tryck **Lita på**.
2. Gå till **Inställningar → Integritet och säkerhet** → skrolla längst ner → slå på **Utvecklarläge (Developer Mode)** → bekräfta så att mobilen startar om.
3. Öppna **LocalDevVPN** → tryck **Connect** (godkänn VPN-profilen).
4. Öppna **SideStore** → logga in med **samma** Apple-ID.
5. Gå till fliken **My Apps** i SideStore → tryck på knappen **`7 DAYS`** bredvid *SideStore* för att göra första signeringen *(tryck Yes / Refresh Now om den frågar om certifikat)*.
6. **Nu kan du dra ur USB-kabeln — du behöver inte datorn längre!**

---

## Del 2 — Hämta & installera Toyota & Lexus Widget från GitHub

1. Öppna **Safari** på din iPhone och gå till projektets GitHub-sida:
   - **Enklast (GitHub Releases — inget GitHub-konto krävs):**
     `https://github.com/Etangberg/toyota-lexus-widgets/releases/latest`
     → tryck på **`ToyotaLexusWidget-X.Y.Z.ipa`** för att ladda ner filen till *Filer*.
   - **Alternativt (GitHub Actions — kräver gratis GitHub-konto):**
     Gå till fliken **Actions → Build iOS IPA (SideStore)** → öppna senaste gröna körningen → ladda ner **`ToyotaLexusWidget-iOS-IPA`** och packa upp `.zip`-filen i *Filer* så att `.ipa`-filen syns.
2. Kontrollera att **LocalDevVPN** är påslagen (**Connected**).
3. Öppna **SideStore → My Apps → tryck `+`** uppe till vänster → välj den nedladdade `.ipa`-filen.
4. **MYCKET VIKTIGT när frågan om App Extensions dyker upp:**
   - Välj **"Keep App Extensions (Register App ID for Each Extension)"**!
   - Då aktiveras App Groups automatiskt så att hemskärmswidgetarna delar inloggning med appen.
   - *(Gratis Apple-ID tillåter 3 appar samtidigt, vilket passar exakt: 1. SideStore, 2. Toyota & Lexus-appen, 3. Widget Extension.)*

---

## Del 3 — Logga in & lägg till widgetar på hemskärmen

1. Öppna **Toyota & Lexus**-appen → gå till fliken **Konto** → logga in med ditt **MyToyota** eller **Lexus Link+ Europa**-konto.
2. Appen känner automatiskt av om din bil är en **Lexus** eller **Toyota** och byter tema, färger, typsnitt, logotyp och hemskärmsikon.
3. Gå till fliken **Klimat** för att ställa in önskad temperatur, defrost, rattvärme m.m.
4. På iPhones hemskärm: håll inne på en tom yta → tryck **`+`** uppe till vänster → sök **Toyota & Lexus** → lägg till:
   - **Small:** Bilklimat (1-tryck + namn & status)
   - **Medium:** Klimat & Hazard (2 knappar)
   - **Medium 4×:** Klimat, Hazard, Lås, Lås upp + Uppdatera

---

## Del 4 — Automatisk 7-dagars förnyelse (noll manuellt underhåll)

Med gratis Apple-ID måste apparna signeras om var 7:e dag, men din iPhone kan sköta det helt själv medan du sover:

1. Öppna Apples inbyggda app **Genvägar (Shortcuts)** → fliken **Automatisering** → tryck **`+`**.
2. Välj **Tid på dagen** → t.ex. **04:00**, **Varje dag**, välj **Kör omedelbart** och stäng av *Meddela vid körning*.
3. Lägg till följande åtgärder i ordning:
   1. **LocalDevVPN → Connect** *(eller Ställ in VPN → Anslut LocalDevVPN)*
   2. **Vänta → 3 sekunder**
   3. **SideStore → Refresh All Apps**
   4. *(Valfritt)* **LocalDevVPN → Disconnect**
4. Klart! Så länge mobilen är på Wi-Fi minst en gång i veckan kl 04:00 förnyas allt helt automatiskt i bakgrunden.

---

## Hur funkar uppdateringar i framtiden?

- **Om Toyota/Lexus ändrar sin EU API-version:** Öppna appen → **Konto → Kolla EU API-version** → tryck **Använd API-header** (1 klick, ingen ominstallation krävs!).
- **När en ny version (`.ipa`) släpps på GitHub:** Ladda ner den nya `.ipa`-filen på din iPhone → importera den med **`+`** i SideStore (med LocalDevVPN igång). SideStore uppdaterar appen på plats och behåller din inloggning och dina inställningar.
