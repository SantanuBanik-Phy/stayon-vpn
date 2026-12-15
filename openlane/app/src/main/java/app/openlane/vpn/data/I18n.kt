package app.openlane.vpn.data

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.util.Locale

enum class AppLanguage(val label: String) { AUTO("Auto"), EN("English"), BN("বাংলা") }

/**
 * App language. The UI is written in English; in Bangla mode every text on screen goes through [tr],
 * which looks it up in [BN] (exact phrases) and then [PATTERNS] (phrases with numbers or names in them).
 * Anything without a translation stays in English, so nothing can break.
 */
object I18n {
    var lang by mutableStateOf(AppLanguage.AUTO)

    val isBangla: Boolean
        get() = when (lang) {
            AppLanguage.BN -> true
            AppLanguage.EN -> false
            AppLanguage.AUTO -> Locale.getDefault().language == "bn"
        }

    fun locale(): Locale = when {
        isBangla -> Locale("bn")
        lang == AppLanguage.EN -> Locale.ENGLISH
        else -> Locale.getDefault()
    }

    fun tr(s: String): String {
        if (!isBangla || s.isEmpty()) return s
        BN[s]?.let { return it }
        for ((re, f) in PATTERNS) {
            val m = re.matchEntire(s) ?: continue
            return f(m.groupValues)
        }
        return s
    }

    /** Small pieces inside longer generated text ("5 min ago"). */
    private fun ago(s: String): String = s
        .replace(Regex("""(\d+) min ago"""), "$1 মিনিট আগে")
        .replace(Regex("""(\d+) h ago"""), "$1 ঘণ্টা আগে")
        .replace(Regex("""(\d+) d ago"""), "$1 দিন আগে")
        .replace("just now", "এইমাত্র")
        .replace("never", "কখনো না")

    private val PATTERNS: List<Pair<Regex, (List<String>) -> String>> = listOf(
        Regex("""(\d+) servers?""") to { g -> "${g[1]}টি সার্ভার" },
        Regex("""(\d+) online""") to { g -> "${g[1]}টি অনলাইন" },
        Regex("""Fastest in (.+)""") to { g -> "দ্রুততম সার্ভার: ${g[1]}" },
        Regex("""(\d+) online · (\d+) known · sorted by ping from your phone""") to
            { g -> "${g[1]}টি অনলাইন · ${g[2]}টি জানা · আপনার ফোন থেকে পিং অনুযায়ী সাজানো" },
        Regex("""(.+) is offline for now""") to { g -> "${g[1]} এখন অফলাইন" },
        Regex("""Connecting to (.+)…""") to { g -> "${g[1]}-এ সংযোগ হচ্ছে…" },
        Regex("""Testing (\d+) servers…""") to { g -> "${g[1]}টি সার্ভার পরীক্ষা করা হচ্ছে…" },
        Regex("""Connecting to (.+)…  ·  (\d+)/(\d+)""") to { g -> "${g[1]}-এ সংযোগ হচ্ছে…  ·  ${g[2]}/${g[3]}" },
        Regex("""Version (.+) is available""") to { g -> "নতুন সংস্করণ ${g[1]} এসেছে" },
        Regex("""Downloading (.+)… (\d+)%""") to { g -> "${g[1]} ডাউনলোড হচ্ছে… ${g[2]}%" },
        Regex("""Version (.+) downloaded, ready to install""") to { g -> "সংস্করণ ${g[1]} ডাউনলোড হয়েছে, ইনস্টলের জন্য প্রস্তুত" },
        Regex("""Openlane (\d.*) is ready""") to { g -> "Openlane ${g[1]} প্রস্তুত" },
        Regex("""(\d+) free servers in (\d+) countries · updated (.+)""") to
            { g -> "${g[2]}টি দেশে ${g[1]}টি ফ্রি সার্ভার · আপডেট ${ago(g[3])}" },
        Regex("""None of the (\d+) servers answered\. Try another country or refresh the list\.""") to
            { g -> "${g[1]}টি সার্ভারের কোনোটি সাড়া দেয়নি। অন্য দেশ বেছে নিন বা তালিকা রিফ্রেশ করুন।" },
        Regex("""(\d+) apps? chosen""") to { g -> "${g[1]}টি অ্যাপ বেছে নেওয়া হয়েছে" },
        Regex("""On: (.+)""") to { g -> "চালু: ${g[1]}" },
        Regex("""On · (.+)""") to { g -> "চালু · ${g[1]}" },
        Regex("""(.+)  ·  TCP servers only""") to { g -> "${g[1]}  ·  শুধু TCP সার্ভার" },
        Regex("""Proxy on \((.+)\): only TCP servers are used\.""") to { g -> "প্রক্সি চালু (${g[1]}): শুধু TCP সার্ভার ব্যবহার হবে।" },
        Regex("""Your IP  (.+)""") to { g -> "আপনার IP  ${g[1]}" },
        Regex("""Tunnel address (.+)""") to { g -> "টানেল ঠিকানা ${g[1]}" },
        Regex("""Exit address (.+)""") to { g -> "বের হওয়ার ঠিকানা ${g[1]}" },
        Regex("""Matches (.+)""") to { g -> "মিলেছে: ${g[1]}" },
        Regex("""Server says (.+)""") to { g -> "সার্ভার বলছে: ${g[1]}" },
        Regex("""(.*)seen (.+)""") to { g -> g[1] + "দেখা গেছে " + ago(g[2]) },
        Regex("""(.+) · (.+) users""") to { g -> "${g[1]} · ${g[2]} জন ব্যবহারকারী" },
    )

    private val BN: Map<String, String> = mapOf(
        // Navigation and home
        "VPN" to "ভিপিএন",
        "Locations" to "লোকেশন",
        "Tools" to "টুলস",
        "Settings" to "সেটিংস",
        "Protected" to "সুরক্ষিত",
        "Not protected" to "সুরক্ষিত নয়",
        "Connecting…" to "সংযোগ হচ্ছে…",
        "Reconnecting…" to "আবার সংযোগ হচ্ছে…",
        "Paused" to "বিরতি",
        "Not connected" to "সংযুক্ত নয়",
        "Tap to connect" to "সংযোগ করতে চাপুন",
        "Tap to resume now" to "এখনই চালু করতে চাপুন",
        "Finding the best server…" to "সেরা সার্ভার খোঁজা হচ্ছে…",
        "Updating the free server list…" to "ফ্রি সার্ভারের তালিকা আপডেট হচ্ছে…",
        "Connect" to "সংযোগ",
        "Disconnect" to "বিচ্ছিন্ন",
        "Kill switch on" to "কিল সুইচ চালু",
        "Internet is held until a server answers, so nothing leaks." to "সার্ভার সাড়া না দেওয়া পর্যন্ত ইন্টারনেট বন্ধ থাকে, তাই কিছুই ফাঁস হয় না।",
        "Couldn't connect" to "সংযোগ করা যায়নি",
        "Try again" to "আবার চেষ্টা করুন",
        "Fastest anywhere" to "যেকোনো জায়গার দ্রুততম",
        "Download" to "ডাউনলোড",
        "Upload" to "আপলোড",
        "Used" to "ব্যবহৃত",
        "Next server" to "পরের সার্ভার",
        "Resume" to "আবার চালু",
        "Pause 15 min" to "১৫ মিনিট বিরতি",
        "No ads · No account · No time limits" to "বিজ্ঞাপন নেই · অ্যাকাউন্ট নেই · সময়ের সীমা নেই",
        "FREE" to "ফ্রি",
        "PROXY" to "প্রক্সি",
        "Choose a theme" to "থিম বেছে নিন",
        "Applies instantly. More options in Settings." to "সঙ্গে সঙ্গে বদলে যায়। আরও অপশন সেটিংসে।",
        "Best server in this country" to "এই দেশের সেরা সার্ভার",
        "Fastest location" to "দ্রুততম লোকেশন",
        "Picked by speed, ping and load" to "গতি, পিং আর চাপ দেখে বাছাই",
        "Connected location" to "সংযুক্ত লোকেশন",
        "Selected location" to "বাছাই করা লোকেশন",
        "Change" to "বদলান",
        "Checking your new location…" to "আপনার নতুন লোকেশন যাচাই হচ্ছে…",
        "Location check unavailable" to "লোকেশন যাচাই করা যাচ্ছে না",
        "Verified" to "যাচাইকৃত",
        "Differs" to "ভিন্ন",
        "Checked" to "যাচাই হয়েছে",
        "Live traffic" to "লাইভ ট্রাফিক",
        "down" to "ডাউন",
        "up" to "আপ",
        "Top locations" to "সেরা লোকেশন",
        "Fastest" to "দ্রুততম",
        "Best right now" to "এই মুহূর্তে সেরা",
        "Offline · alert on" to "অফলাইন · সতর্কতা চালু",
        "Offline now" to "এখন অফলাইন",
        "offline" to "অফলাইন",
        "No free server online right now" to "এই মুহূর্তে কোনো ফ্রি সার্ভার অনলাইনে নেই",
        "Free volunteer servers come and go. Openlane checks the list all the time and will alert you when one appears." to
            "ফ্রি স্বেচ্ছাসেবী সার্ভার আসে আর যায়। Openlane সবসময় তালিকা দেখে, নতুন সার্ভার এলেই আপনাকে জানাবে।",
        "Free volunteer servers come and go. Openlane checks the list all the time. Turn on the alert to hear when one appears." to
            "ফ্রি স্বেচ্ছাসেবী সার্ভার আসে আর যায়। Openlane সবসময় তালিকা দেখে। সার্ভার এলে জানতে সতর্কতা চালু করুন।",
        "Connected" to "সংযুক্ত",
        // Log
        "Connection log" to "সংযোগের লগ",
        "Nothing yet. Connect once and every step shows here." to "এখনো কিছু নেই। একবার সংযোগ করলে প্রতিটি ধাপ এখানে দেখা যাবে।",
        // Proxy
        "Proxy" to "প্রক্সি",
        "Off" to "বন্ধ",
        "Send the VPN through an HTTP or SOCKS5 proxy. Handy when Wi-Fi, school, office or a mobile network blocks VPNs. A proxy carries TCP only, so Openlane picks TCP servers while it's on." to
            "ভিপিএনকে HTTP বা SOCKS5 প্রক্সির মাধ্যমে পাঠান। ওয়াই-ফাই, স্কুল, অফিস বা মোবাইল নেটওয়ার্ক ভিপিএন আটকালে কাজে লাগে। প্রক্সি শুধু TCP বহন করে, তাই চালু থাকলে Openlane TCP সার্ভার বেছে নেয়।",
        "Proxy type" to "প্রক্সির ধরন",
        "Proxy address" to "প্রক্সির ঠিকানা",
        "1.2.3.4, proxy.example.com, or paste a link" to "1.2.3.4, proxy.example.com, অথবা লিংক পেস্ট করুন",
        "Port" to "পোর্ট",
        "Username" to "ইউজারনেম",
        "Password" to "পাসওয়ার্ড",
        "optional" to "ঐচ্ছিক",
        "Test proxy" to "প্রক্সি পরীক্ষা",
        "Save & use" to "সেভ করে চালু করুন",
        "Proxy works" to "প্রক্সি কাজ করছে",
        "Proxy turned off" to "প্রক্সি বন্ধ করা হয়েছে",
        "Proxy saved. It's used from the next connection." to "প্রক্সি সেভ হয়েছে। পরের সংযোগ থেকে ব্যবহার হবে।",
        "Proxy saved and turned on" to "প্রক্সি সেভ হয়েছে এবং চালু হয়েছে",
        "Your proxy login stays on this phone. A proxy only sees encrypted VPN traffic, but it can see which VPN server you use. Formats you can paste: host:port, user:pass@host:port, http://… or socks5://…" to
            "আপনার প্রক্সি লগইন এই ফোনেই থাকে। প্রক্সি শুধু এনক্রিপ্ট করা ভিপিএন ট্রাফিক দেখে, তবে কোন ভিপিএন সার্ভার ব্যবহার করছেন তা দেখতে পারে। যেভাবে পেস্ট করতে পারেন: host:port, user:pass@host:port, http://… বা socks5://…",
        // Locations
        "Best" to "সেরা",
        "Ping" to "পিং",
        "Speed" to "গতি",
        "Name" to "নাম",
        "All" to "সব",
        "Favourites" to "প্রিয়",
        "Search country, city code or IP" to "দেশ, শহরের কোড বা IP খুঁজুন",
        "Most wanted" to "সবচেয়ে চাওয়া",
        "Free servers come and go during the day. Tap an offline country to get an alert when one comes online." to
            "দিনের বেলায় ফ্রি সার্ভার আসে আর যায়। অফলাইন দেশে চাপ দিন, সার্ভার অনলাইনে এলে জানিয়ে দেব।",
        "Fastest available" to "দ্রুততম উপলব্ধ",
        "Tests the top servers from your phone and picks the best" to "আপনার ফোন থেকে সেরা সার্ভারগুলো পরীক্ষা করে সবচেয়ে ভালোটি বেছে নেয়",
        "My servers" to "আমার সার্ভার",
        "Import .ovpn" to ".ovpn ইমপোর্ট",
        "Have your own server, or a Proton VPN free account? Import its OpenVPN file for a private, non-volunteer connection." to
            "নিজের সার্ভার বা Proton VPN-এর ফ্রি অ্যাকাউন্ট আছে? এর OpenVPN ফাইল ইমপোর্ট করে নিজস্ব সংযোগ ব্যবহার করুন।",
        "Remove" to "সরান",
        "Free servers by country" to "দেশ অনুযায়ী ফ্রি সার্ভার",
        "Show servers" to "সার্ভার দেখান",
        "Nothing matches. Try another name or clear the filter." to "কিছু মেলেনি। অন্য নাম দিন বা ফিল্টার মুছুন।",
        "Free servers are run by volunteers through the VPN Gate project (University of Tsukuba). Great for changing country; for strong privacy from the server operator, import your own server." to
            "ফ্রি সার্ভারগুলো VPN Gate প্রকল্পের (সুকুবা বিশ্ববিদ্যালয়) স্বেচ্ছাসেবীরা চালান। দেশ বদলানোর জন্য দারুণ; সার্ভার পরিচালকের কাছ থেকে কড়া গোপনীয়তা চাইলে নিজের সার্ভার ইমপোর্ট করুন।",
        "Offline" to "অফলাইন",
        "Alert on" to "সতর্কতা চালু",
        "My server" to "আমার সার্ভার",
        "Import server" to "সার্ভার ইমপোর্ট",
        "This doesn't look like an OpenVPN (.ovpn) file." to "এটি OpenVPN (.ovpn) ফাইল বলে মনে হচ্ছে না।",
        "This server needs a login." to "এই সার্ভারে লগইন লাগবে।",
        "Save & connect" to "সেভ করে সংযোগ",
        "Cancel" to "বাতিল",
        // Settings
        "Changes to DNS, split tunnelling and LAN apply the next time you connect." to "DNS, স্প্লিট টানেলিং ও LAN-এর পরিবর্তন পরের সংযোগে কার্যকর হবে।",
        "Look & feel" to "চেহারা ও অনুভূতি",
        "Language" to "ভাষা",
        "Glass effect" to "গ্লাস ইফেক্ট",
        "Frosted see-through cards. Turn off for solid cards" to "ঝাপসা স্বচ্ছ কার্ড। বন্ধ করলে কার্ড নিরেট হবে",
        "Glass transparency" to "গ্লাসের স্বচ্ছতা",
        "Clear" to "পরিষ্কার",
        "Frosted" to "ঝাপসা",
        "Milky" to "দুধসাদা",
        "Almost solid" to "প্রায় নিরেট",
        "Less see-through" to "কম স্বচ্ছ",
        "More see-through" to "বেশি স্বচ্ছ",
        "Moving background" to "চলমান ব্যাকগ্রাউন্ড",
        "Slowly drifting colour glow. Turn off to save a little battery" to "ধীরে ভেসে বেড়ানো রঙের আভা। একটু ব্যাটারি বাঁচাতে বন্ধ করুন",
        "Match my wallpaper" to "ওয়ালপেপারের সাথে মিলিয়ে নিন",
        "Use Material You accent colours with the theme's backdrop" to "থিমের ব্যাকগ্রাউন্ডের সাথে Material You রং ব্যবহার করুন",
        "Stay protected" to "সুরক্ষিত থাকুন",
        "Kill switch" to "কিল সুইচ",
        "Block the internet while the VPN reconnects, so nothing leaks" to "ভিপিএন আবার সংযোগের সময় ইন্টারনেট বন্ধ রাখে, তাই কিছুই ফাঁস হয় না",
        "Block connections without VPN" to "ভিপিএন ছাড়া সংযোগ আটকান",
        "Android's own always-on lock. Turn on \"Always-on VPN\" and \"Block connections\" for Openlane." to
            "অ্যান্ড্রয়েডের নিজস্ব সবসময়-চালু লক। Openlane-এর জন্য \"Always-on VPN\" ও \"Block connections\" চালু করুন।",
        "Auto-switch servers" to "নিজে থেকে সার্ভার বদল",
        "If a server fails or drops, move to the next best one by itself" to "কোনো সার্ভার কাজ না করলে বা বিচ্ছিন্ন হলে নিজে থেকেই পরের সেরাটিতে যায়",
        "Dead-connection detection" to "মৃত সংযোগ শনাক্তকরণ",
        "Spot \"connected but nothing loads\" and fix it" to "\"সংযুক্ত কিন্তু কিছুই লোড হচ্ছে না\" ধরে ফেলে ঠিক করে",
        "Verify location" to "লোকেশন যাচাই",
        "Check where your traffic really comes out after connecting" to "সংযোগের পর আপনার ট্রাফিক আসলে কোথা থেকে বের হচ্ছে দেখে",
        "Drop alerts" to "বিচ্ছিন্ন হলে সতর্কতা",
        "Loud notification if the VPN goes down" to "ভিপিএন বন্ধ হয়ে গেলে জোরালো নোটিফিকেশন",
        "DNS & blocking" to "DNS ও ব্লকিং",
        "DNS servers, comma separated" to "DNS সার্ভার, কমা দিয়ে আলাদা করুন",
        "VPN server's DNS" to "ভিপিএন সার্ভারের DNS",
        "Use what the VPN server hands out (falls back to Cloudflare)." to "ভিপিএন সার্ভার যা দেয় তা ব্যবহার করে (না পেলে Cloudflare)।",
        "Fast and private." to "দ্রুত ও গোপনীয়।",
        "Block ads & trackers" to "বিজ্ঞাপন ও ট্র্যাকার আটকান",
        "AdGuard DNS: blocks ads, trackers and phishing." to "AdGuard DNS: বিজ্ঞাপন, ট্র্যাকার ও ফিশিং আটকায়।",
        "Block malware" to "ম্যালওয়্যার আটকান",
        "Quad9: blocks known malicious domains." to "Quad9: পরিচিত ক্ষতিকর ডোমেইন আটকায়।",
        "Family filter" to "ফ্যামিলি ফিল্টার",
        "AdGuard Family: blocks adult content, forces SafeSearch." to "AdGuard Family: প্রাপ্তবয়স্ক কনটেন্ট আটকায়, SafeSearch চালু রাখে।",
        "Custom" to "নিজের মতো",
        "Up to 4 DNS servers you choose." to "আপনার বাছাই করা সর্বোচ্চ ৪টি DNS সার্ভার।",
        "Split tunnelling" to "স্প্লিট টানেলিং",
        "All apps use the VPN" to "সব অ্যাপ ভিপিএন ব্যবহার করবে",
        "Skip the VPN for chosen apps" to "বাছাই করা অ্যাপ ভিপিএন ছাড়া চলবে",
        "Banking or local apps go direct" to "ব্যাংকিং বা স্থানীয় অ্যাপ সরাসরি চলবে",
        "Only chosen apps use the VPN" to "শুধু বাছাই করা অ্যাপ ভিপিএন ব্যবহার করবে",
        "Everything else goes direct" to "বাকি সব সরাসরি চলবে",
        "Choose apps" to "অ্যাপ বাছুন",
        "No apps chosen yet" to "এখনো কোনো অ্যাপ বাছা হয়নি",
        "Connection" to "সংযোগ",
        "Protocol" to "প্রোটোকল",
        "TCP gets through strict Wi-Fi and firewalls. UDP is usually faster." to "TCP কড়া ওয়াই-ফাই ও ফায়ারওয়াল পার হয়। UDP সাধারণত দ্রুত।",
        "Automatic" to "স্বয়ংক্রিয়",
        "Connect through a proxy" to "প্রক্সির মাধ্যমে সংযোগ",
        "Off. Use one if your network blocks VPNs" to "বন্ধ। নেটওয়ার্ক ভিপিএন আটকালে ব্যবহার করুন",
        "Allow local network" to "লোকাল নেটওয়ার্ক চালু রাখুন",
        "Printers, Chromecast and your router stay reachable" to "প্রিন্টার, ক্রোমকাস্ট ও রাউটার ব্যবহার করা যাবে",
        "Needs Android 13 or newer" to "অ্যান্ড্রয়েড ১৩ বা নতুন লাগবে",
        "Auto-connect" to "স্বয়ংক্রিয় সংযোগ",
        "Connect when the phone starts" to "ফোন চালু হলে সংযোগ",
        "Connect when I open the app" to "অ্যাপ খুললে সংযোগ",
        "Auto-connect goes to" to "স্বয়ংক্রিয় সংযোগ যাবে",
        "Where I was last" to "শেষবার যেখানে ছিলাম",
        "Fastest server" to "দ্রুততম সার্ভার",
        "My favourite" to "আমার প্রিয়",
        "The first country or server you starred" to "প্রথম যে দেশ বা সার্ভারে তারা দিয়েছেন",
        "App updates" to "অ্যাপ আপডেট",
        "Checking…" to "যাচাই হচ্ছে…",
        "You have the newest version" to "আপনার কাছে সর্বশেষ সংস্করণ আছে",
        "Tap to check now" to "এখনই দেখতে চাপুন",
        "Check for updates automatically" to "নিজে থেকে আপডেট খুঁজুন",
        "Looks for a new version when you open the app" to "অ্যাপ খুললে নতুন সংস্করণ খোঁজে",
        "Help & about" to "সাহায্য ও পরিচিতি",
        "Copy it if something goes wrong" to "সমস্যা হলে কপি করে নিন",
        "Battery optimisation" to "ব্যাটারি অপ্টিমাইজেশন",
        "If Android stops the VPN in the background, set Openlane to \"Unrestricted\"" to "অ্যান্ড্রয়েড পেছনে ভিপিএন বন্ধ করে দিলে Openlane-কে \"Unrestricted\" করুন",
        "No ads, no account, no tracking, no time limits. Nothing about you is collected or sent anywhere by the app." to
            "বিজ্ঞাপন নেই, অ্যাকাউন্ট নেই, ট্র্যাকিং নেই, সময়ের সীমা নেই। অ্যাপটি আপনার কোনো তথ্য সংগ্রহ করে না বা কোথাও পাঠায় না।",
        "Credits" to "কৃতজ্ঞতা",
        "About free servers" to "ফ্রি সার্ভার সম্পর্কে",
        "A newer version with fixes and improvements." to "সমাধান ও উন্নতিসহ নতুন সংস্করণ।",
        "Allow Openlane to install updates, then tap Install." to "Openlane-কে আপডেট ইনস্টলের অনুমতি দিন, তারপর ইনস্টল চাপুন।",
        "Install" to "ইনস্টল",
        "Retry" to "আবার চেষ্টা",
        "Later" to "পরে",
        "Update now" to "এখনই আপডেট",
        "Back" to "পেছনে",
        "Ticked apps skip the VPN" to "টিক দেওয়া অ্যাপ ভিপিএন ছাড়া চলবে",
        "Only ticked apps use the VPN" to "শুধু টিক দেওয়া অ্যাপ ভিপিএন ব্যবহার করবে",
        "Split tunnelling is off, choices are saved for later" to "স্প্লিট টানেলিং বন্ধ, বাছাই পরে ব্যবহারের জন্য সেভ থাকবে",
        "Search apps" to "অ্যাপ খুঁজুন",
        "Show system apps" to "সিস্টেম অ্যাপ দেখান",
        // Tools
        "Speed test" to "স্পিড টেস্ট",
        "Ready" to "প্রস্তুত",
        "Measuring ping…" to "পিং মাপা হচ্ছে…",
        "Down" to "ডাউন",
        "Up" to "আপ",
        "Stop" to "থামান",
        "Speed test failed. Check the connection and try again." to "স্পিড টেস্ট ব্যর্থ। সংযোগ দেখে আবার চেষ্টা করুন।",
        "Test again" to "আবার পরীক্ষা",
        "Start test" to "পরীক্ষা শুরু",
        "What websites see" to "ওয়েবসাইট যা দেখে",
        "Check your public IP" to "আপনার পাবলিক IP দেখুন",
        "See the address and location websites get from you" to "ওয়েবসাইট আপনার কাছ থেকে কোন ঠিকানা ও লোকেশন পায় দেখুন",
        "VPN is off: this is your real address" to "ভিপিএন বন্ধ: এটাই আপনার আসল ঠিকানা",
        "Couldn't reach the IP lookup services." to "IP যাচাইয়ের সার্ভিসে পৌঁছানো যায়নি।",
        "Check now" to "এখনই দেখুন",
        "Check again" to "আবার দেখুন",
        "Not connected. Details about the tunnel show here while the VPN is on." to "সংযুক্ত নয়। ভিপিএন চালু থাকলে টানেলের বিস্তারিত এখানে দেখা যাবে।",
        "Server" to "সার্ভার",
        "DNS" to "DNS",
        "Connected for" to "সংযুক্ত আছে",
        "Downloaded" to "ডাউনলোড হয়েছে",
        "Uploaded" to "আপলোড হয়েছে",
        "Through proxy" to "প্রক্সির মাধ্যমে",
        "Off · for networks that block VPNs" to "বন্ধ · যে নেটওয়ার্ক ভিপিএন আটকায় তার জন্য",
        "See every step, copy it for help" to "প্রতিটি ধাপ দেখুন, সাহায্যের জন্য কপি করুন",
        // Themes
        "Auto" to "অটো",
        "Theme" to "থিম",
    )
}
