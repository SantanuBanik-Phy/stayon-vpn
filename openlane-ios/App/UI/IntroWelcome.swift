import SwiftUI

/// The opening animation (about 2 seconds, once per launch, tap to skip): the shield flies in and
/// settles, the star lights up with a ring of light, a shine crosses it, then the name rises.
struct IntroView: View {
    var done: () -> Void
    @State private var start = Date()
    private let duration: Double = {
        let ms = UserDefaults.standard.integer(forKey: "OLIntroMs")
        return ms > 0 ? Double(ms) / 1000 : 2.1
    }()

    var body: some View {
        TimelineView(.animation) { tl in
            let t = min(tl.date.timeIntervalSince(start) / duration, 1)
            ZStack {
                LinearGradient(colors: [Color(hex: 0x050817), Color(hex: 0x0A0F2C), Color(hex: 0x120B2E)], startPoint: .top, endPoint: .bottom)
                RadialGradient(colors: [Color(hex: 0x6D5BFF).opacity(0.45 * ease(t, 0.1, 0.5)), .clear], center: .center, startRadius: 0, endRadius: 260)
                VStack(spacing: 22) {
                    ZStack {
                        // Ring of light when the star lights up.
                        Circle()
                            .stroke(Color(hex: 0x5CF2D6).opacity(0.6 * (1 - ease(t, 0.45, 0.8))), lineWidth: 2)
                            .frame(width: 150, height: 150)
                            .scaleEffect(0.6 + 0.9 * ease(t, 0.45, 0.8))
                        OpenlaneMark(tile: false, shine: t > 0.55 && t < 0.85 ? (t - 0.55) / 0.3 : nil)
                            .frame(width: 150, height: 150)
                            .scaleEffect(0.4 + 0.6 * spring(ease(t, 0, 0.45)))
                            .rotationEffect(.degrees(-14 * (1 - ease(t, 0, 0.45))))
                            .opacity(ease(t, 0, 0.25))
                            .shadow(color: Color(hex: 0x7A6BFF).opacity(0.6), radius: 30)
                    }
                    VStack(spacing: 6) {
                        Text(verbatim: "Openlane")
                            .font(.system(size: 34, weight: .bold, design: .rounded))
                            .foregroundStyle(LinearGradient(colors: [Color(hex: 0x5CF2D6), Color(hex: 0x4C7DFF), Color(hex: 0xB28CFF)], startPoint: .leading, endPoint: .trailing))
                        LText("Your private lane to anywhere")
                            .font(.system(size: 15, weight: .medium))
                            .foregroundColor(.white.opacity(0.75))
                    }
                    .offset(y: 24 * (1 - ease(t, 0.6, 0.95)))
                    .opacity(ease(t, 0.6, 0.95))
                }
            }
            .ignoresSafeArea()
            .onChange(of: t >= 1) { finished in if finished { done() } }
        }
        .contentShape(Rectangle())
        .onTapGesture { done() }
        .onAppear { start = Date() }
    }

    private func ease(_ t: Double, _ a: Double, _ b: Double) -> Double {
        let x = min(max((t - a) / (b - a), 0), 1)
        return x * x * (3 - 2 * x)
    }

    private func spring(_ x: Double) -> Double {
        // A small overshoot, then settle.
        x + 0.15 * sin(x * .pi)
    }
}

/// First-run tour: four short pages, then "Get started".
struct WelcomeView: View {
    @Environment(\.palette) private var pal
    @ObservedObject private var settings = AppSettings.shared
    @State private var page = 0

    private struct Page {
        var icon: String
        var title: String
        var text: String
    }

    private let pages: [Page] = [
        Page(icon: "", title: "Welcome to Openlane", text: "A free VPN with no sign-up, no ads and no time limits."),
        Page(icon: "globe.asia.australia.fill", title: "Free servers worldwide",
             text: "Volunteer servers in many countries. Openlane picks the fastest one for you and tries the next if one doesn't answer."),
        Page(icon: "checkmark.shield.fill", title: "Proton VPN, your way",
             text: "Use your own Proton login, or import Proton's WireGuard file for the fastest connection. It stays on this iPhone."),
        Page(icon: "hand.raised.fill", title: "One tap on Allow",
             text: "The first time you connect, iPhone asks to add a VPN configuration. Tap Allow, then confirm with Face ID or your passcode."),
    ]

    var body: some View {
        ZStack {
            Backdrop()
            VStack(spacing: 0) {
                HStack {
                    HStack(spacing: 8) {
                        OpenlaneMark(tile: true).frame(width: 28, height: 28)
                        Text(verbatim: "Openlane").font(.system(size: 17, weight: .bold)).foregroundColor(pal.text)
                    }
                    Spacer()
                    Button { finish() } label: { LText("Skip").font(.system(size: 15, weight: .semibold)).foregroundColor(pal.subtext) }
                }
                .padding(.horizontal, 22)
                .padding(.top, 12)
                TabView(selection: $page) {
                    ForEach(pages.indices, id: \.self) { i in
                        VStack(spacing: 26) {
                            Spacer()
                            if pages[i].icon.isEmpty {
                                ShiningMark(tile: true).frame(width: 130, height: 130)
                                    .shadow(color: pal.accent3.opacity(0.5), radius: 30)
                            } else {
                                ZStack {
                                    Circle().fill(LinearGradient(colors: [pal.accent, pal.accent2, pal.accent3], startPoint: .topLeading, endPoint: .bottomTrailing))
                                    Image(systemName: pages[i].icon).font(.system(size: 52, weight: .semibold)).foregroundColor(.white)
                                }
                                .frame(width: 130, height: 130)
                                .shadow(color: pal.accent2.opacity(0.45), radius: 28)
                            }
                            VStack(spacing: 12) {
                                LText(pages[i].title).font(.system(size: 26, weight: .bold)).foregroundColor(pal.text).multilineTextAlignment(.center)
                                LText(pages[i].text).font(.system(size: 16)).foregroundColor(pal.subtext).multilineTextAlignment(.center)
                            }
                            .padding(.horizontal, 32)
                            Spacer()
                            Spacer()
                        }
                        .tag(i)
                    }
                }
                .tabViewStyle(.page(indexDisplayMode: .never))
                HStack(spacing: 6) {
                    ForEach(pages.indices, id: \.self) { i in
                        Capsule().fill(i == page ? pal.accent : pal.line).frame(width: i == page ? 22 : 7, height: 7)
                    }
                }
                .animation(.spring(), value: page)
                .padding(.bottom, 20)
                Button {
                    if page < pages.count - 1 { withAnimation { page += 1 } } else { finish() }
                } label: {
                    LText(page < pages.count - 1 ? "Next" : "Get started")
                        .font(.system(size: 17, weight: .bold))
                        .foregroundColor(pal.dark ? .black : .white)
                        .frame(maxWidth: .infinity)
                        .padding(.vertical, 16)
                        .background(Capsule().fill(LinearGradient(colors: [pal.accent, pal.accent2], startPoint: .leading, endPoint: .trailing)))
                }
                .buttonStyle(PressScale())
                .padding(.horizontal, 24)
                .padding(.bottom, 24)
                .accessibilityIdentifier("welcome-next")
            }
        }
    }

    private func finish() {
        withAnimation(.easeOut(duration: 0.3)) { settings.onboarded = true }
    }
}
