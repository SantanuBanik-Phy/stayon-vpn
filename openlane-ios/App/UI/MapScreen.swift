import SwiftUI

/// Full-screen world map: a glowing pin (with its flag) for every country you can connect to.
/// Pinch or double-tap to zoom, tap a pin to connect there.
struct MapScreen: View {
    @Environment(\.palette) private var pal
    @Environment(\.dismiss) private var dismiss
    @ObservedObject private var settings = AppSettings.shared
    @ObservedObject private var repo = ServerRepository.shared
    @ObservedObject private var proton = ProtonServers.shared
    @ObservedObject private var vpn = VPNController.shared
    @State private var scale: CGFloat = 1
    @State private var baseScale: CGFloat = 1
    @State private var offset: CGSize = .zero
    @State private var baseOffset: CGSize = .zero

    private var isProton: Bool { settings.service == .proton }

    struct Place: Identifiable {
        var code: String
        var ping: Int?
        var id: String { code }
    }

    private var places: [Place] {
        if isProton { return proton.countries.map { Place(code: $0.code, ping: $0.bestPing) } }
        return repo.countries.map { Place(code: $0.code, ping: $0.bestPing) }
    }

    var body: some View {
        ZStack {
            Backdrop()
            VStack(spacing: 12) {
                HStack {
                    Button { dismiss() } label: {
                        Image(systemName: "chevron.left").font(.system(size: 17, weight: .bold)).foregroundColor(pal.text)
                            .frame(width: 40, height: 40).background(Circle().fill(pal.faint))
                    }
                    VStack(alignment: .leading, spacing: 2) {
                        LText("World map").font(.system(size: 22, weight: .bold)).foregroundColor(pal.text)
                        Text(verbatim: T("\(places.count) countries · \(isProton ? "Proton VPN" : "Free servers")"))
                            .font(.system(size: 12)).foregroundColor(pal.subtext)
                    }
                    Spacer()
                }
                .padding(.horizontal, 16)
                .padding(.top, 12)
                GeometryReader { geo in
                    let w = geo.size.width
                    let h = w * 40 / 96
                    ZStack(alignment: .topLeading) {
                        WorldDots(from: Countries.here, to: vpn.phase == .connected ? vpn.current?.countryCode : nil,
                                  animate: vpn.phase == .connected)
                            .frame(width: w, height: h)
                        ForEach(places) { p in
                            if let pt = WorldDots.point(p.code) {
                                Button { go(p.code) } label: {
                                    VStack(spacing: 0) {
                                        Text(verbatim: Countries.flag(p.code)).font(.system(size: 13 / max(scale, 1) + 3))
                                        Circle().fill(pal.accent).frame(width: 6, height: 6)
                                            .shadow(color: pal.accent, radius: 4)
                                    }
                                }
                                .buttonStyle(.plain)
                                .position(x: pt.x * w, y: pt.y * h - 6)
                            }
                        }
                    }
                    .frame(width: w, height: h)
                    .scaleEffect(scale)
                    .offset(offset)
                    .frame(width: geo.size.width, height: geo.size.height)
                    .clipped()
                    .contentShape(Rectangle())
                    .gesture(
                        MagnificationGesture()
                            .onChanged { v in scale = min(max(baseScale * v, 1), 5) }
                            .onEnded { _ in baseScale = scale }
                            .simultaneously(with: DragGesture()
                                .onChanged { v in offset = CGSize(width: baseOffset.width + v.translation.width, height: baseOffset.height + v.translation.height) }
                                .onEnded { _ in baseOffset = offset })
                    )
                    .onTapGesture(count: 2) {
                        withAnimation(.spring()) {
                            if scale > 1.5 { scale = 1; offset = .zero } else { scale = 2.5 }
                            baseScale = scale
                            baseOffset = offset
                        }
                    }
                }
                .background(RoundedRectangle(cornerRadius: 24, style: .continuous).fill(pal.faint))
                .clipShape(RoundedRectangle(cornerRadius: 24, style: .continuous))
                .padding(.horizontal, 12)
                ScrollView(.horizontal, showsIndicators: false) {
                    HStack(spacing: 8) {
                        ForEach(places.sorted { ($0.ping ?? 9999) < ($1.ping ?? 9999) }) { p in
                            Button { go(p.code) } label: {
                                HStack(spacing: 6) {
                                    Text(verbatim: Countries.flag(p.code))
                                    Text(verbatim: Countries.shortName(p.code)).font(.system(size: 13, weight: .semibold)).foregroundColor(pal.text)
                                    if let ms = p.ping { Text(verbatim: "\(ms) ms").font(.system(size: 11)).foregroundColor(pal.good) }
                                }
                                .padding(.horizontal, 12).padding(.vertical, 9)
                                .background(Capsule().fill(pal.faint))
                            }
                            .buttonStyle(PressScale())
                        }
                    }
                    .padding(.horizontal, 16)
                }
                HStack(spacing: 10) {
                    Image(systemName: "hand.tap.fill").foregroundColor(pal.accent2)
                    LText("Tap a glowing pin to connect there. Pinch or double-tap to zoom.").font(.system(size: 12)).foregroundColor(pal.subtext)
                }
                .padding(.horizontal, 20)
                .padding(.bottom, 20)
            }
        }
    }

    private func go(_ code: String) {
        vpn.reconnect(to: isProton ? .proton(code) : .country(code), mode: isProton ? .proton : .free)
        Router.shared.tab = .vpn
        dismiss()
    }
}
