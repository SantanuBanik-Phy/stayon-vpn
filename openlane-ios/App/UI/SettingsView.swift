import SwiftUI

struct SettingsView: View {
    @Environment(\.palette) private var pal
    @ObservedObject private var settings = AppSettings.shared
    @ObservedObject private var i18n = I18n.shared
    @ObservedObject private var router = Router.shared

    private var version: String {
        let v = Bundle.main.object(forInfoDictionaryKey: "CFBundleShortVersionString") as? String ?? "1.0"
        let b = Bundle.main.object(forInfoDictionaryKey: "CFBundleVersion") as? String ?? "1"
        return "\(v) (\(b))"
    }

    var body: some View {
        ScrollView(showsIndicators: false) {
            VStack(alignment: .leading, spacing: 12) {
                LText("Settings").font(.system(size: 30, weight: .bold)).foregroundColor(pal.text).padding(.top, 8)

                SectionTitle("Language")
                GlassCard(padding: 10) {
                    Segmented(options: [AppLanguage.en, .bn, .auto], selection: $i18n.lang, label: { $0.label },
                              icon: { $0 == .auto ? "gearshape" : ($0 == .en ? "textformat" : "character.book.closed") })
                }

                SectionTitle("Look & feel")
                GlassCard {
                    VStack(alignment: .leading, spacing: 14) {
                        LText("Appearance").font(.system(size: 14, weight: .semibold)).foregroundColor(pal.text)
                        Segmented(options: [Appearance.light, .dark, .auto], selection: $settings.appearance, label: { $0.label }, icon: { $0.icon })
                        LText("Colour theme").font(.system(size: 14, weight: .semibold)).foregroundColor(pal.text)
                        HStack(spacing: 10) {
                            plainButton(dark: false)
                            plainButton(dark: true)
                        }
                        ThemeSwatches()
                        Divider().overlay(pal.line)
                        ToggleRow(icon: "square.on.square.dashed", title: "Glass effect", subtitle: "Frosted see-through cards. Turn off for solid cards", isOn: $settings.glassOn)
                        if settings.glassOn {
                            VStack(alignment: .leading, spacing: 4) {
                                LText("Glass transparency").font(.system(size: 13, weight: .semibold)).foregroundColor(pal.text)
                                Slider(value: $settings.glassOpacity, in: 0...0.4).tint(pal.accent)
                                HStack {
                                    LText("More see-through").font(.system(size: 11)).foregroundColor(pal.subtext)
                                    Spacer()
                                    LText("More solid").font(.system(size: 11)).foregroundColor(pal.subtext)
                                }
                            }
                        }
                        ToggleRow(icon: "sparkles", title: "Motion", subtitle: "Moving glow and the logo's shine", isOn: $settings.motion)
                    }
                }

                SectionTitle("Connection")
                GlassCard {
                    VStack(alignment: .leading, spacing: 16) {
                        ToggleRow(icon: "lock.shield.fill", title: "Kill switch",
                                  subtitle: "Block the internet if the VPN drops, so nothing leaks. iPhone may briefly block some Apple services too.",
                                  isOn: $settings.killSwitch)
                        ToggleRow(icon: "infinity", title: "Always-on VPN",
                                  subtitle: "iPhone turns the VPN back on by itself after a restart or a dropped network.",
                                  isOn: $settings.alwaysOn)
                        ToggleRow(icon: "arrow.triangle.branch", title: "Try the next server automatically",
                                  subtitle: "If a server doesn't answer, Openlane moves on to the next one.",
                                  isOn: $settings.autoFailover)
                        ToggleRow(icon: "checkmark.seal.fill", title: "Verify exit location",
                                  subtitle: "Check the country websites see after connecting.",
                                  isOn: $settings.verifyExit)
                        ToggleRow(icon: "printer.fill", title: "Allow local network",
                                  subtitle: "Printers, TVs and other devices at home stay reachable.",
                                  isOn: $settings.allowLan)
                        VStack(alignment: .leading, spacing: 8) {
                            RowLabel(icon: "arrow.left.arrow.right", title: "Protocol", subtitle: "Auto tries UDP first (faster), then TCP (gets through strict networks).")
                            Segmented(options: ProtoPref.allCases, selection: $settings.protoPref, label: { $0.label })
                        }
                        VStack(alignment: .leading, spacing: 8) {
                            RowLabel(icon: "arrow.triangle.2.circlepath", title: "Rotating IP", subtitle: "Switch to a new server every few minutes.")
                            Segmented(options: [0, 10, 30, 60], selection: $settings.rotateMinutes, label: { $0 == 0 ? "Off" : "\($0) min" })
                        }
                    }
                }

                SectionTitle("DNS")
                GlassCard(padding: 6) {
                    VStack(spacing: 0) {
                        ForEach(DnsMode.allCases) { m in
                            Button { settings.dnsMode = m } label: {
                                HStack(spacing: 12) {
                                    Image(systemName: settings.dnsMode == m ? "largecircle.fill.circle" : "circle")
                                        .foregroundColor(settings.dnsMode == m ? pal.accent : pal.subtext)
                                    VStack(alignment: .leading, spacing: 2) {
                                        LText(m.label).font(.system(size: 14, weight: .semibold)).foregroundColor(pal.text)
                                        LText(m.blurb).font(.system(size: 12)).foregroundColor(pal.subtext)
                                    }
                                    Spacer()
                                }
                                .padding(10)
                                .contentShape(Rectangle())
                            }
                            .buttonStyle(.plain)
                        }
                        if settings.dnsMode == .custom {
                            TextField("1.1.1.1, 9.9.9.9", text: $settings.customDns)
                                .keyboardType(.numbersAndPunctuation)
                                .textInputAutocapitalization(.never)
                                .disableAutocorrection(true)
                                .padding(12)
                                .background(RoundedRectangle(cornerRadius: 12).fill(pal.faint))
                                .padding(10)
                        }
                    }
                }

                SectionTitle("Accounts")
                GlassCard(padding: 6) {
                    VStack(spacing: 0) {
                        Button { router.sheet = .proton } label: {
                            HStack { RowLabel(icon: "checkmark.shield.fill", title: "Proton VPN", subtitle: "Login and WireGuard files"); Image(systemName: "chevron.right").foregroundColor(pal.subtext) }
                                .padding(10).contentShape(Rectangle())
                        }.buttonStyle(.plain)
                        Divider().overlay(pal.line).padding(.leading, 56)
                        Button { router.sheet = .proxy } label: {
                            HStack { RowLabel(icon: "network", title: "Proxy", subtitle: settings.proxy.isSet ? settings.proxy.summary : "Not set"); Image(systemName: "chevron.right").foregroundColor(pal.subtext) }
                                .padding(10).contentShape(Rectangle())
                        }.buttonStyle(.plain)
                    }
                }

                SectionTitle("About")
                GlassCard {
                    VStack(alignment: .leading, spacing: 10) {
                        HStack(spacing: 12) {
                            OpenlaneMark(tile: true).frame(width: 48, height: 48)
                            VStack(alignment: .leading, spacing: 2) {
                                Text(verbatim: "Openlane VPN for iPhone").font(.system(size: 16, weight: .bold)).foregroundColor(pal.text)
                                Text(verbatim: T("Version") + " " + version).font(.system(size: 12)).foregroundColor(pal.subtext)
                            }
                        }
                        LText("No ads, no account, no time limits. Free servers come from VPN Gate volunteers (University of Tsukuba). Proton VPN uses your own login. Nothing about you is collected by Openlane.")
                            .font(.system(size: 12)).foregroundColor(pal.subtext)
                        LText("On iPhone, Apple doesn't let VPN apps choose which apps skip the VPN (split tunnelling), so that Android feature isn't here.")
                            .font(.system(size: 12)).foregroundColor(pal.subtext)
                        Button {
                            settings.onboarded = false
                        } label: {
                            LText("Show the welcome tour again").font(.system(size: 13, weight: .semibold)).foregroundColor(pal.accent2)
                        }
                    }
                }
            }
            .padding(.horizontal, 16)
            .padding(.bottom, 110)
        }
    }

    private func plainButton(dark: Bool) -> some View {
        let on = settings.style == .plain && settings.appearance == (dark ? .dark : .light)
        return Button {
            withAnimation { settings.style = .plain; settings.appearance = dark ? .dark : .light }
        } label: {
            HStack(spacing: 6) {
                if on { Image(systemName: "checkmark").font(.system(size: 12, weight: .bold)) }
                LText(dark ? "Plain dark" : "Plain white").font(.system(size: 14, weight: .semibold))
            }
            .foregroundColor(dark ? .white : .black)
            .frame(maxWidth: .infinity)
            .padding(.vertical, 11)
            .background(RoundedRectangle(cornerRadius: 12, style: .continuous).fill(dark ? Color.black : Color.white))
            .overlay(RoundedRectangle(cornerRadius: 12, style: .continuous).stroke(on ? pal.accent : pal.line, lineWidth: on ? 2 : 1))
        }
        .buttonStyle(PressScale())
    }
}

/// Small round swatches, five per row.
struct ThemeSwatches: View {
    @Environment(\.palette) private var pal
    @ObservedObject private var settings = AppSettings.shared

    var body: some View {
        LazyVGrid(columns: Array(repeating: GridItem(.flexible(), spacing: 8), count: 5), spacing: 12) {
            ForEach(ThemeStyle.allCases) { st in
                let p = Palette.make(st, dark: pal.dark)
                let on = settings.style == st
                Button { withAnimation { settings.style = st } } label: {
                    VStack(spacing: 5) {
                        ZStack {
                            Circle().fill(LinearGradient(colors: [p.base[1], p.base[2]], startPoint: .top, endPoint: .bottom))
                            Circle().fill(RadialGradient(colors: [p.accent2, p.accent3.opacity(0.6)], center: .topLeading, startRadius: 2, endRadius: 26))
                                .padding(6)
                            if on {
                                Image(systemName: "checkmark").font(.system(size: 12, weight: .heavy)).foregroundColor(.white)
                            }
                        }
                        .frame(width: 40, height: 40)
                        .overlay(Circle().stroke(on ? pal.accent : pal.line, lineWidth: on ? 2.5 : 1))
                        LText(st.label).font(.system(size: 11)).foregroundColor(on ? pal.accent : pal.subtext).lineLimit(1)
                    }
                }
                .buttonStyle(.plain)
            }
        }
    }
}
