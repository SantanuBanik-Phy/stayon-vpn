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
    @State private var focused = false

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
                                        // Sizes shrink as the map grows, so pins look the same at any zoom.
                                        Text(verbatim: Countries.flag(p.code)).font(.system(size: 17 / scale))
                                        Circle().fill(pal.accent).frame(width: 7 / scale, height: 7 / scale)
                                            .shadow(color: pal.accent, radius: 4 / scale)
                                    }
                                }
                                .buttonStyle(.plain)
                                .position(x: pt.x * w, y: pt.y * h - 8 / scale)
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
                            .onChanged { v in scale = min(max(baseScale * v, 1), 6) }
                            .onEnded { _ in
                                baseScale = scale
                                withAnimation(.spring()) { offset = clamp(offset, w: w, h: h, box: geo.size) }
                                baseOffset = offset
                            }
                            .simultaneously(with: DragGesture()
                                .onChanged { v in offset = CGSize(width: baseOffset.width + v.translation.width, height: baseOffset.height + v.translation.height) }
                                .onEnded { _ in
                                    withAnimation(.spring()) { offset = clamp(offset, w: w, h: h, box: geo.size) }
                                    baseOffset = offset
                                })
                    )
                    .onTapGesture(count: 2) {
                        withAnimation(.spring()) {
                            if scale > fitScale(h: h, box: geo.size) + 0.3 { focus(w: w, h: h, box: geo.size) } else {
                                scale = min(scale * 2, 6)
                                offset = clamp(offset, w: w, h: h, box: geo.size)
                            }
                            baseScale = scale
                            baseOffset = offset
                        }
                    }
                    .onAppear { if !focused { focused = true; focus(w: w, h: h, box: geo.size) } }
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

    /// A portrait phone has room to spare: start zoomed in so the map fills the card.
    private func fitScale(h: CGFloat, box: CGSize) -> CGFloat {
        max(1, min(box.height / h * 0.8, 2.8))
    }

    /// Opens on the place that matters: the connected country and home, or just home.
    private func focus(w: CGFloat, h: CGFloat, box: CGSize) {
        scale = fitScale(h: h, box: box)
        baseScale = scale
        let home = WorldDots.point(Countries.here) ?? CGPoint(x: 0.7, y: 0.4)
        var p = home
        if vpn.phase == .connected, let there = WorldDots.point(vpn.current?.countryCode) {
            p = CGPoint(x: (home.x + there.x) / 2, y: (home.y + there.y) / 2)
        }
        let o = CGSize(width: -(p.x - 0.5) * w * scale, height: -(p.y - 0.5) * h * scale)
        offset = clamp(o, w: w, h: h, box: box)
        baseOffset = offset
    }

    /// Keeps the map inside the card (no empty space beside it).
    private func clamp(_ o: CGSize, w: CGFloat, h: CGFloat, box: CGSize) -> CGSize {
        let mx = max(0, (w * scale - box.width) / 2)
        let my = max(0, (h * scale - box.height) / 2)
        return CGSize(width: min(max(o.width, -mx), mx), height: min(max(o.height, -my), my))
    }

    private func go(_ code: String) {
        vpn.reconnect(to: isProton ? .proton(code) : .country(code), mode: isProton ? .proton : .free)
        Router.shared.tab = .vpn
        dismiss()
    }
}
