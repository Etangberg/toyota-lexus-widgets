# Toyota & Lexus Widget för iPhone (iOS 17+ / SideStore)

En enda enhetlig iOS-app för både **Lexus** och **Toyota** (Europa / Sverige).
Vid inloggning känner appen automatiskt av ditt bilmärke och anpassar hela appen, **hemskärmswidgetarna** och även **appikonen på hemskärmen**:
- **Lexus:** Nobel-typsnitt, Obsidian Dark + Champagne Gold / Sonic Silver Light + Lexus-logotyp & Lexus-appikon + stolsvärme/ventilation.
- **Toyota:** Univers LT Pro-typsnitt, Carbon Dark + Toyota Red / Architectural Silver Light + Toyota-logotyp & Toyota-appikon.
- **3 interaktiva hemskärmswidgetar (iOS 17+):** Small (Klimat), Medium (Klimat & Hazard) och Medium 4× (Klimat, Hazard, Lås, Lås upp + Väck/Uppdatera) — plus **Siri & Apple Genvägar**.

---

## Steg 1: Skapa `.ipa`-filen (helt gratis, ingen Mac krävs)

Eftersom Apple bara tillåter att iOS-appar kompileras på macOS finns två enkla sätt att bygga `ToyotaLexusWidget-1.0.0.ipa`:

### Alternativ A — Via GitHub Actions (Gratis, ingen Mac behövs)
1. Pusha repot (eller ladda upp filerna från `ToyotaLexusWidget-iOS-1.0.0.zip` i en privat GitHub-repo om du vill ha med Nobel/Univers-fonterna och loggorna).
2. Gå till fliken **Actions** på GitHub → välj **Build iOS IPA (SideStore)** → klicka **Run workflow**.
3. Efter ~2 minuter laddar du ner **`ToyotaLexusWidget-iOS-IPA`** under *Artifacts* och packar upp `.ipa`-filen.

### Alternativ B — På en Mac (med Xcode)
1. Packa upp `ToyotaLexusWidget-iOS-1.0.0.zip` (alla typsnitt och loggor ingår redan!).
2. Öppna Terminal i mappen och kör:
   ```bash
   brew install xcodegen
   ./build-ipa.sh
   ```
3. Färdig `.ipa` skapas som `build/ToyotaLexusWidget-1.0.0.ipa` (eller öppna `ToyotaLexusWidget.xcodeproj` direkt i Xcode och klicka **Run** till din iPhone).

---

## Steg 2: Installera på iPhone med SideStore (0 kr/år, gratis Apple-ID)

Du behöver bara en dator (Windows eller Mac) **en enda gång** för att lägga in SideStore:

1. Följ den officiella guiden på **sidestore.io** för att installera **SideStore** via AltServer (tar ~5 min).
2. Ladda ner den kostnadsfria VPN-appen som SideStore använder lokalt på mobilen (t.ex. **StosVPN** eller **LocalDevVPN** i App Store — skickar ingen trafik externt, bara loopback på din iPhone).
3. Skicka `ToyotaLexusWidget-1.0.0.ipa` till din iPhone (via Google Drive-appen → *Öppna i* → **SideStore**, eller spara i *Filer* och välj `+` inne i SideStore).
4. **VIKTIGT när SideStore frågar om App Extensions:**
   - Välj **"Keep App Extensions (Register App ID for Each Extension)"**!
   - Då registreras App Group (`ALTAppGroups`) automatiskt mot ditt gratis Apple-ID så att **hemskärmswidgetarna** kan dela inloggning och styra bilen.
   - Du använder exakt **3 av 3** tillåtna appar på ett gratis Apple-ID:
     1. SideStore
     2. Toyota & Lexus Widget (huvudappen)
     3. Widget Extension (hemskärmswidgetarna)

---

## Steg 3: Helt automatisk 7-dagars förnyelse (ingen manuell signering)

Gratis Apple-ID-signering gäller i 7 dagar åt gången, men din iPhone förnyar den helt själv i bakgrunden:

1. Öppna Apples inbyggda app **Genvägar (Shortcuts)** → fliken **Automatisering** → tryck `+`.
2. Välj **Tid på dagen**, t.ex. **04:00 varje dag** (välj *Kör omedelbart* och stäng av *Meddela vid körning*).
3. Lägg till dessa åtgärder:
   - **Anslut StosVPN / LocalDevVPN** (lokal loopback-VPN för SideStore)
   - **SideStore → Refresh All Apps**
   - *(Valfritt)* **Koppla från VPN**
4. Klart! Så länge mobilen är på Wi-Fi minst en gång i veckan kl 04:00 förnyas både appen och widgetarna helt automatiskt utan att du någonsin behöver koppla in en dator.

---

## Steg 4: Lägg till widgetar på hemskärmen

1. Öppna **Toyota & Lexus**-appen → logga in under fliken **Konto** med ditt MyToyota- eller Lexus Link+ Europa-konto.
2. Appen känner av din bil, laddar rätt **Lexus**- eller **Toyota**-design och byter hemskärmsikon automatiskt.
3. Gå till iPhones hemskärm → håll inne på en tom yta → tryck **`+`** uppe till vänster → sök **Toyota & Lexus** → välj **Small (Klimat)**, **Medium (Klimat & Hazard)** eller **Medium 4× (Alla kontroller)**.
