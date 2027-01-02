// DesignSystem/Shapes.swift — the burst behind an app's icon, pieces that connect (filter, split button,
// tiles), and the filled surface of a card.
import SwiftUI

/// A soft ten-pointed burst, the tablet app's shape for an app's icon.
struct BurstShape: Shape {
    private static let tips = 10
    /// Outer and inner radius, as parts of the box.
    private static let outer = 0.495, inner = 0.375
    /// How far along each edge a corner starts to round.
    private static let softness = 0.42

    func path(in rect: CGRect) -> Path {
        let side = min(rect.width, rect.height), count = Self.tips * 2
        let corners = (0..<count).map { i -> CGPoint in
            let angle = -Double.pi / 2 + Double(i) * .pi / Double(Self.tips)
            let r = side * (i.isMultiple(of: 2) ? Self.outer : Self.inner)
            return CGPoint(x: rect.midX + r * cos(angle), y: rect.midY + r * sin(angle))
        }
        func between(_ a: CGPoint, _ b: CGPoint) -> CGPoint {
            CGPoint(x: a.x + (b.x - a.x) * Self.softness, y: a.y + (b.y - a.y) * Self.softness)
        }
        var path = Path()
        for i in 0..<count {
            let corner = corners[i]
            let start = between(corner, corners[(i + count - 1) % count]), end = between(corner, corners[(i + 1) % count])
            if i == 0 { path.move(to: start) } else { path.addLine(to: start) }
            path.addQuadCurve(to: end, control: corner)
        }
        path.closeSubpath()
        return path
    }
}

extension UnevenRoundedRectangle {
    /// One of several pieces in a row: round on the side that ends the row, tight where it meets the next.
    /// `edge` nil = round on both sides.
    static func connected(_ radius: CGFloat, edge: HorizontalEdge?, joint: CGFloat = Theme.Radius.joint) -> UnevenRoundedRectangle {
        let leading = edge == .trailing ? joint : radius, trailing = edge == .leading ? joint : radius
        return UnevenRoundedRectangle(topLeadingRadius: leading, bottomLeadingRadius: leading, bottomTrailingRadius: trailing,
                                      topTrailingRadius: trailing, style: .continuous)
    }

    /// A piece that isn't at either end.
    static var middle: UnevenRoundedRectangle {
        let r = Theme.Radius.joint
        return UnevenRoundedRectangle(topLeadingRadius: r, bottomLeadingRadius: r, bottomTrailingRadius: r, topTrailingRadius: r, style: .continuous)
    }
}

private struct Surface<S: InsettableShape>: ViewModifier {
    let fill: Color
    let shape: S
    @Environment(\.colorSchemeContrast) private var contrast

    func body(content: Content) -> some View {
        content
            .background(fill, in: shape)
            .overlay { if contrast == .increased { shape.strokeBorder(Theme.Palette.line, lineWidth: 1) } }
    }
}

extension View {
    /// A filled card. The fill alone separates it from the window; Increase Contrast adds an outline.
    func surface<S: InsettableShape>(_ fill: Color, in shape: S) -> some View { modifier(Surface(fill: fill, shape: shape)) }
}
