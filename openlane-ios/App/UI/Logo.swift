import SwiftUI

/// Openlane's mark (same drawing as the Android icon): a gradient shield for protection, faint globe
/// lines for the world, and a white open lane rising to a four-point star — your private path anywhere.
struct OpenlaneMark: View {
    /// Draws the night-blue tile behind it (app icon look).
    var tile = false
    /// 0...1: how far the light band has travelled across (nil = no shine).
    var shine: Double?

    var body: some View {
        Canvas { ctx, size in
            // Crop around the shield when there's no tile, so it fills the frame.
            let crop: CGFloat = tile ? 0 : 18
            let scale = min(size.width, size.height) / (108 - 2 * crop)
            ctx.translateBy(x: (size.width - 108 * scale) / 2, y: (size.height - 108 * scale) / 2)
            ctx.scaleBy(x: scale, y: scale)
            if tile {
                let r = Path(roundedRect: CGRect(x: 0, y: 0, width: 108, height: 108), cornerRadius: 24)
                ctx.fill(r, with: .radialGradient(Gradient(colors: [Color(hex: 0x2E2A8C), Color(hex: 0x120F48), Color(hex: 0x05061C)]),
                                                  center: CGPoint(x: 54, y: 44), startRadius: 0, endRadius: 70))
            }
            ctx.fill(Path(ellipseIn: CGRect(x: 10, y: 10, width: 88, height: 88)),
                     with: .radialGradient(Gradient(colors: [Color(hex: 0x7A6BFF, alpha: tile ? 0.55 : 0.35), Color(hex: 0x2E3EDC, alpha: 0)]),
                                           center: CGPoint(x: 54, y: 54), startRadius: 0, endRadius: 44))
            let shield = Self.shieldPath()
            ctx.fill(shield, with: .linearGradient(
                Gradient(stops: [
                    .init(color: Color(hex: 0x5CF2D6), location: 0),
                    .init(color: Color(hex: 0x1FB8F0), location: 0.3),
                    .init(color: Color(hex: 0x4A2EE0), location: 0.6),
                    .init(color: Color(hex: 0x8A2BE8), location: 0.82),
                    .init(color: Color(hex: 0xF0369E), location: 1),
                ]),
                startPoint: CGPoint(x: 30, y: 22), endPoint: CGPoint(x: 80, y: 88)))
            var inner = ctx
            inner.clip(to: shield)
            // Glass highlight.
            var gloss = Path()
            gloss.move(to: CGPoint(x: 20, y: 20))
            gloss.addLine(to: CGPoint(x: 62, y: 20))
            gloss.addLine(to: CGPoint(x: 20, y: 62))
            gloss.closeSubpath()
            inner.fill(gloss, with: .color(.white.opacity(0.18)))
            // Globe lines.
            var globe = Path()
            globe.addEllipse(in: CGRect(x: 35, y: 34, width: 38, height: 38))
            globe.addEllipse(in: CGRect(x: 45.5, y: 34, width: 17, height: 38))
            globe.move(to: CGPoint(x: 35, y: 53))
            globe.addLine(to: CGPoint(x: 73, y: 53))
            globe.move(to: CGPoint(x: 37.5, y: 44))
            globe.addCurve(to: CGPoint(x: 70.5, y: 44), control1: CGPoint(x: 46, y: 46.5), control2: CGPoint(x: 62, y: 46.5))
            globe.move(to: CGPoint(x: 37.5, y: 62))
            globe.addCurve(to: CGPoint(x: 70.5, y: 62), control1: CGPoint(x: 46, y: 59.5), control2: CGPoint(x: 62, y: 59.5))
            inner.stroke(globe, with: .color(.white.opacity(0.38)), lineWidth: 1.3)
            // The lane.
            var lane = Path()
            lane.move(to: CGPoint(x: 45, y: 90))
            lane.addLine(to: CGPoint(x: 63, y: 90))
            lane.addLine(to: CGPoint(x: 55.3, y: 40))
            lane.addLine(to: CGPoint(x: 52.7, y: 40))
            lane.closeSubpath()
            inner.fill(lane, with: .linearGradient(Gradient(colors: [.white, .white.opacity(0.35)]),
                                                   startPoint: CGPoint(x: 54, y: 86), endPoint: CGPoint(x: 54, y: 38)))
            var dashes = Path()
            for (a, b) in [(86.0, 80.0), (75.0, 70.0), (65.5, 62.0), (58.0, 55.5)] {
                dashes.move(to: CGPoint(x: 54, y: a))
                dashes.addLine(to: CGPoint(x: 54, y: b))
            }
            inner.stroke(dashes, with: .color(Color(hex: 0x4A2EE0)), style: StrokeStyle(lineWidth: 1.4, lineCap: .round))
            if let sh = shine {
                // A light band glides across the shield.
                let x = -30 + 168 * sh
                var band = Path()
                band.move(to: CGPoint(x: x, y: 0))
                band.addLine(to: CGPoint(x: x + 14, y: 0))
                band.addLine(to: CGPoint(x: x - 26, y: 108))
                band.addLine(to: CGPoint(x: x - 40, y: 108))
                band.closeSubpath()
                inner.fill(band, with: .color(.white.opacity(0.22)))
            }
            // The star.
            ctx.fill(Path(ellipseIn: CGRect(x: 42, y: 25, width: 24, height: 24)),
                     with: .radialGradient(Gradient(stops: [
                        .init(color: .white.opacity(0.95), location: 0),
                        .init(color: Color(hex: 0xC8FFF4, alpha: 0.5), location: 0.35),
                        .init(color: Color(hex: 0xC8FFF4, alpha: 0), location: 1),
                     ]), center: CGPoint(x: 54, y: 37), startRadius: 0, endRadius: 12))
            var star = Path()
            star.move(to: CGPoint(x: 54, y: 30))
            star.addCurve(to: CGPoint(x: 61, y: 37), control1: CGPoint(x: 54.8, y: 35.3), control2: CGPoint(x: 55.7, y: 36.2))
            star.addCurve(to: CGPoint(x: 54, y: 44), control1: CGPoint(x: 55.7, y: 37.8), control2: CGPoint(x: 54.8, y: 38.7))
            star.addCurve(to: CGPoint(x: 47, y: 37), control1: CGPoint(x: 53.2, y: 38.7), control2: CGPoint(x: 52.3, y: 37.8))
            star.addCurve(to: CGPoint(x: 54, y: 30), control1: CGPoint(x: 52.3, y: 36.2), control2: CGPoint(x: 53.2, y: 35.3))
            star.closeSubpath()
            ctx.fill(star, with: .color(.white))
            ctx.stroke(shield, with: .linearGradient(Gradient(stops: [
                .init(color: .white.opacity(0.9), location: 0),
                .init(color: .white.opacity(0.15), location: 0.5),
                .init(color: .white.opacity(0.5), location: 1),
            ]), startPoint: CGPoint(x: 28, y: 22), endPoint: CGPoint(x: 80, y: 88)), lineWidth: 1.6)
        }
    }

    static func shieldPath() -> Path {
        var p = Path()
        p.move(to: CGPoint(x: 54, y: 21))
        p.addCurve(to: CGPoint(x: 80.5, y: 28.5), control1: CGPoint(x: 62, y: 26.5), control2: CGPoint(x: 71.5, y: 28.5))
        p.addLine(to: CGPoint(x: 80.5, y: 52))
        p.addCurve(to: CGPoint(x: 54, y: 88), control1: CGPoint(x: 80.5, y: 69.5), control2: CGPoint(x: 69.5, y: 80.5))
        p.addCurve(to: CGPoint(x: 27.5, y: 52), control1: CGPoint(x: 38.5, y: 80.5), control2: CGPoint(x: 27.5, y: 69.5))
        p.addLine(to: CGPoint(x: 27.5, y: 28.5))
        p.addCurve(to: CGPoint(x: 54, y: 21), control1: CGPoint(x: 36.5, y: 28.5), control2: CGPoint(x: 46, y: 26.5))
        p.closeSubpath()
        return p
    }
}

/// The mark with a steady shine that glides across every few seconds (Santanu's choice on Android:
/// no comet, no pulse — just a calm shine).
struct ShiningMark: View {
    var tile = false
    @ObservedObject private var settings = AppSettings.shared

    var body: some View {
        if settings.motion {
            TimelineView(.animation(minimumInterval: 1 / 30)) { tl in
                let t = tl.date.timeIntervalSinceReferenceDate.truncatingRemainder(dividingBy: 4.5)
                OpenlaneMark(tile: tile, shine: t < 1.4 ? t / 1.4 : nil)
            }
        } else {
            OpenlaneMark(tile: tile)
        }
    }
}
