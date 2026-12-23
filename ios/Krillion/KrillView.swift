import SwiftUI
import Foundation
import UIKit

/// The krill, drawn with Canvas so it scales cleanly everywhere.
struct KrillView: View {
    var tilt: Double = 0
    var wiggle: Double = 0
    var glow: Bool = true

    var body: some View {
        Canvas { context, size in
            let w = size.width
            let h = size.height
            var ctx = context
            ctx.translateBy(x: w * 0.5, y: h * 0.5)
            ctx.rotate(by: .degrees(tilt))
            ctx.translateBy(x: -w * 0.5, y: -h * 0.5)

            let cx = w * 0.50 + wiggle * w * 0.02
            let cy = h * 0.50
            let len = w * 0.66
            let th = h * 0.40

            if glow {
                let radius = w * 0.46
                let rect = CGRect(x: cx - radius, y: cy - radius, width: radius * 2, height: radius * 2)
                ctx.fill(
                    Path(ellipseIn: rect),
                    with: .radialGradient(
                        Gradient(colors: [Color(red: 1, green: 0.56, blue: 0.64).opacity(0.35), .clear]),
                        center: CGPoint(x: cx, y: cy),
                        startRadius: 2,
                        endRadius: radius
                    )
                )
            }

            // tail fan
            var tail = Path()
            tail.move(to: CGPoint(x: cx - len * 0.42, y: cy))
            tail.addLine(to: CGPoint(x: cx - len * 0.72, y: cy - th * 0.55 + wiggle * th * 0.12))
            tail.addLine(to: CGPoint(x: cx - len * 0.62, y: cy))
            tail.addLine(to: CGPoint(x: cx - len * 0.72, y: cy + th * 0.55 + wiggle * th * 0.12))
            tail.closeSubpath()
            ctx.fill(tail, with: .color(Color(red: 1.0, green: 0.494, blue: 0.604)))

            // little legs
            for i in 0..<5 {
                let x = cx + len * (0.24 - Double(i) * 0.13)
                var leg = Path()
                leg.move(to: CGPoint(x: x, y: cy + th * 0.28))
                leg.addLine(to: CGPoint(x: x - len * 0.04, y: cy + th * 0.62))
                ctx.stroke(
                    leg,
                    with: .color(Color(red: 1.0, green: 0.655, blue: 0.722)),
                    style: StrokeStyle(lineWidth: w * 0.014, lineCap: .round)
                )
            }

            // body
            var body = Path()
            body.move(to: CGPoint(x: cx + len * 0.48, y: cy))
            body.addCurve(
                to: CGPoint(x: cx - len * 0.44, y: cy - th * 0.08),
                control1: CGPoint(x: cx + len * 0.30, y: cy - th * 0.62),
                control2: CGPoint(x: cx - len * 0.10, y: cy - th * 0.44)
            )
            body.addLine(to: CGPoint(x: cx - len * 0.44, y: cy + th * 0.08))
            body.addCurve(
                to: CGPoint(x: cx + len * 0.48, y: cy),
                control1: CGPoint(x: cx - len * 0.10, y: cy + th * 0.44),
                control2: CGPoint(x: cx + len * 0.30, y: cy + th * 0.62)
            )
            body.closeSubpath()
            ctx.fill(
                body,
                with: .linearGradient(
                    Gradient(colors: [Color(red: 1.0, green: 0.788, blue: 0.733), Color(red: 1.0, green: 0.616, blue: 0.69)]),
                    startPoint: CGPoint(x: cx + len * 0.46, y: cy),
                    endPoint: CGPoint(x: cx - len * 0.46, y: cy)
                )
            )

            // segments
            for i in 1..<5 {
                let x = cx + len * (0.32 - Double(i) * 0.16)
                var seg = Path()
                seg.move(to: CGPoint(x: x, y: cy - th * 0.26))
                seg.addLine(to: CGPoint(x: x, y: cy + th * 0.26))
                ctx.stroke(seg, with: .color(.white.opacity(0.33)), style: StrokeStyle(lineWidth: w * 0.012, lineCap: .round))
            }

            // eye
            let eye = CGPoint(x: cx + len * 0.33, y: cy - th * 0.11)
            ctx.fill(
                Path(ellipseIn: CGRect(x: eye.x - th * 0.14, y: eye.y - th * 0.14, width: th * 0.28, height: th * 0.28)),
                with: .color(.white)
            )
            let pupil = CGPoint(x: cx + len * 0.345, y: cy - th * 0.11)
            ctx.fill(
                Path(ellipseIn: CGRect(x: pupil.x - th * 0.075, y: pupil.y - th * 0.075, width: th * 0.15, height: th * 0.15)),
                with: .color(Color(red: 0.027, green: 0.10, blue: 0.184))
            )

            // antennae
            var antenna1 = Path()
            antenna1.move(to: CGPoint(x: cx + len * 0.46, y: cy - th * 0.10))
            antenna1.addQuadCurve(
                to: CGPoint(x: cx + len * 0.78, y: cy - th * 0.34),
                control: CGPoint(x: cx + len * 0.62, y: cy - th * 0.48)
            )
            ctx.stroke(
                antenna1,
                with: .color(Color(red: 1.0, green: 0.702, blue: 0.757)),
                style: StrokeStyle(lineWidth: w * 0.014, lineCap: .round)
            )
            var antenna2 = Path()
            antenna2.move(to: CGPoint(x: cx + len * 0.46, y: cy - th * 0.02))
            antenna2.addQuadCurve(
                to: CGPoint(x: cx + len * 0.76, y: cy - th * 0.10),
                control: CGPoint(x: cx + len * 0.62, y: cy + th * 0.06)
            )
            ctx.stroke(
                antenna2,
                with: .color(Color(red: 1.0, green: 0.702, blue: 0.757)),
                style: StrokeStyle(lineWidth: w * 0.014, lineCap: .round)
            )
        }
    }
}

/// Animated ocean: surface light at the top, abyss at the bottom, drifting marine snow
/// and a bubble burst when the krill drops.
struct OceanBackgroundView: View {
    var depthFraction: Double
    var burst: Double = 1
    var burstCenter: CGPoint = CGPoint(x: 0.5, y: 0.42)
    var sinking: Bool = false

    var body: some View {
        TimelineView(.animation) { timeline in
            Canvas { context, size in
                let t = timeline.date.timeIntervalSinceReferenceDate
                let f = min(max(depthFraction, 0), 1)

                let top = mix(Palette.surface, Color(red: 0.027, green: 0.106, blue: 0.18), f)
                let mid = mix(Palette.mid, Color(red: 0.016, green: 0.063, blue: 0.114), f)
                let bottom = mix(Color(red: 0.02, green: 0.098, blue: 0.169), Palette.deep, f)
                context.fill(
                    Path(CGRect(origin: .zero, size: size)),
                    with: .linearGradient(
                        Gradient(colors: [top, mid, bottom]),
                        startPoint: .zero,
                        endPoint: CGPoint(x: 0, y: size.height)
                    )
                )

                // Light rays from the surface, fading with depth.
                let rayAlpha = max(0.22 * (1 - f), 0)
                if rayAlpha > 0.01 {
                    for i in 0..<5 {
                        let baseX = size.width * (0.12 + Double(i) * 0.19) + sin(t * 0.5 + Double(i) * 0.5) * size.width * 0.02
                        var ray = Path()
                        ray.move(to: CGPoint(x: baseX, y: 0))
                        ray.addLine(to: CGPoint(x: baseX + size.width * 0.07, y: 0))
                        ray.addLine(to: CGPoint(x: baseX + size.width * 0.22, y: size.height * 0.72))
                        ray.addLine(to: CGPoint(x: baseX + size.width * 0.02, y: size.height * 0.72))
                        ray.closeSubpath()
                        context.fill(
                            ray,
                            with: .linearGradient(
                                Gradient(colors: [Color(red: 0.75, green: 0.95, blue: 1.0).opacity(rayAlpha), .clear]),
                                startPoint: .zero,
                                endPoint: CGPoint(x: 0, y: size.height * 0.72)
                            )
                        )
                    }
                }

                // Zone lines.
                for z in [0.16, 0.34, 0.52, 0.72, 0.90] {
                    var line = Path()
                    line.move(to: CGPoint(x: size.width * 0.06, y: size.height * z))
                    line.addLine(to: CGPoint(x: size.width * 0.94, y: size.height * z))
                    context.stroke(line, with: .color(.white.opacity(0.07)), lineWidth: 1.5)
                }

                // Marine snow drifting upward.
                for i in 0..<46 {
                    let rx = seeded(i * 3 + 1)
                    let ry = seeded(i * 3 + 2)
                    let speed = 0.5 + seeded(i * 3 + 3) * 1.6
                    var phase = (ry - t * 0.035 * speed).truncatingRemainder(dividingBy: 1)
                    if phase < 0 { phase += 1 }
                    let x = rx * size.width + sin(t * 0.6 + rx * 6.283) * 8
                    let r = 1.0 + speed * 1.2
                    context.fill(
                        Path(ellipseIn: CGRect(x: x - r, y: phase * size.height - r, width: r * 2, height: r * 2)),
                        with: .color(.white.opacity(0.12 + 0.10 * speed))
                    )
                }

                // Bubble burst around the krill when it starts to sink.
                if burst > 0.001 && burst < 0.999 {
                    let cx = burstCenter.x * size.width
                    let cy = burstCenter.y * size.height
                    let ease = 1 - (1 - burst) * (1 - burst)
                    for i in 0..<18 {
                        let rx = seeded(300 + i * 3)
                        let ry = 0.35 + seeded(300 + i * 3 + 1) * 0.65
                        let sz = 0.3 + seeded(300 + i * 3 + 2) * 0.9
                        let dx = (rx - 0.5) * size.width * 0.55
                        let dy = -(ry * size.height * 0.16) * ease - 18
                        let alpha = (1 - burst) * 0.85
                        let rr = 3 + sz * 5.5
                        let p = CGPoint(x: cx + dx, y: cy + dy)
                        context.fill(
                            Path(ellipseIn: CGRect(x: p.x - rr, y: p.y - rr, width: rr * 2, height: rr * 2)),
                            with: .color(Palette.cyan.opacity(alpha * 0.55))
                        )
                        context.fill(
                            Path(ellipseIn: CGRect(x: p.x - rr * 0.55, y: p.y - rr * 0.55, width: rr * 0.9, height: rr * 0.9)),
                            with: .color(.white.opacity(alpha * 0.8))
                        )
                    }
                    if sinking {
                        let ring = size.width * (0.12 + 0.22 * ease)
                        context.stroke(
                            Path(ellipseIn: CGRect(x: cx - ring, y: cy - ring, width: ring * 2, height: ring * 2)),
                            with: .color(Palette.cyan.opacity((1 - burst) * 0.5)),
                            lineWidth: 3
                        )
                    }
                }
            }
        }
        .ignoresSafeArea()
    }

    private func mix(_ a: Color, _ b: Color, _ t: Double) -> Color {
        let ua = UIColor(a)
        let ub = UIColor(b)
        var ar: CGFloat = 0, ag: CGFloat = 0, ab: CGFloat = 0, aa: CGFloat = 0
        var br: CGFloat = 0, bg: CGFloat = 0, bb: CGFloat = 0, ba: CGFloat = 0
        ua.getRed(&ar, green: &ag, blue: &ab, alpha: &aa)
        ub.getRed(&br, green: &bg, blue: &bb, alpha: &ba)
        let k = CGFloat(min(max(t, 0), 1))
        return Color(red: Double(ar + (br - ar) * k), green: Double(ag + (bg - ag) * k), blue: Double(ab + (bb - ab) * k))
    }

    private func seeded(_ n: Int) -> Double {
        let x = sin(Double(n) * 12.9898 + 78.233) * 43758.5453
        return x - floor(x)
    }
}
