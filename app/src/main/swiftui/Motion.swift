import SwiftUI

// How things move. The spring is the damped one of OpenSwiftUI (Animation/…/SpringAnimation.swift), the curves are its UnitCurve (MIT).

/// The time of the frame which is being drawn.
final class Beat {
    static var now = 0.0
    /// Something still moves: another frame is needed.
    static var busy = false
}

final class Motion {
    let how: String
    let seconds: Double
    /// Of a spring: the square root of its stiffness and how much it is damped.
    private let omega: Double
    private let damping: Double

    init(_ how: String, _ seconds: Double, _ damping: Double = 1) {
        self.how = how
        self.seconds = max(0.001, seconds)
        self.damping = damping
        omega = 2 * Double.pi / max(0.01, seconds)
    }

    static let gentle = Motion("spring", 0.4, 1)
    static let quick = Motion("spring", 0.3, 0.86)
    static let page = Motion("spring", 0.5, 1)

    static func of(_ n: Node?) -> Motion? {
        guard let n = n else { return nil }
        let how = n.text(0) ?? "default"
        let seconds = n.number(1) ?? 0.35
        if how == "default" { return Motion("spring", 0.5, 1) }
        if how == "bouncy" { return Motion("spring", 0.5, 0.7) }
        return Motion(how, seconds, n.number(2) ?? 1)
    }

    private var springs: Bool { how == "spring" }

    /// How far it still is after `t` seconds, when it began `far` away with the speed `v`.
    func rest(_ t: Double, _ far: Double, _ v: Double) -> Double {
        if t <= 0 { return far }
        if !springs { return t >= seconds ? 0 : far * (1 - curve(t / seconds)) }
        if damping < 1 {
            let d = omega * sqrt(1 - damping * damping)
            return exp(-damping * omega * t) * (far * cos(d * t) + (v + damping * omega * far) / d * sin(d * t))
        }
        return exp(-omega * t) * (far + (v + omega * far) * t)
    }

    func speed(_ t: Double, _ far: Double, _ v: Double) -> Double {
        (rest(t + 0.002, far, v) - rest(t, far, v)) / 0.002
    }

    func over(_ t: Double, _ far: Double, _ v: Double, _ close: Double) -> Bool {
        if !springs { return t >= seconds }
        return t > seconds * 6 || (t > seconds * 0.5 && abs(rest(t, far, v)) < close && abs(speed(t, far, v)) < close * 20)
    }

    /// Leaves at once and arrives slowly.
    static func standard(_ t: Double) -> Double { t <= 0 ? 0 : t >= 1 ? 1 : bezier(0.4, 0, 0.2, 1, t) }

    private func curve(_ t: Double) -> Double {
        switch how {
        case "standard": return Motion.standard(t)
        case "easeInOut": return bezier(0.42, 0, 0.58, 1, t)
        case "easeOut": return bezier(0, 0, 0.58, 1, t)
        case "easeIn": return bezier(0.42, 0, 1, 1, t)
        default: return t
        }
    }
}

private func bezier(_ ax: Double, _ ay: Double, _ bx: Double, _ by: Double, _ x: Double) -> Double {
    let c = 3 * ax
    let b = 3 * (bx - ax) - c
    let a = 1 - c - b
    var t = x
    for _ in 0..<8 {
        let e = ((a * t + b) * t + c) * t - x
        if abs(e) < 0.0005 { break }
        let d = (3 * a * t + 2 * b) * t + c
        if abs(d) < 0.000001 { break }
        t -= e / d
    }
    let cy = 3 * ay
    let bb = 3 * (by - ay) - cy
    let aa = 1 - cy - bb
    return ((aa * t + bb) * t + cy) * t
}

/// A number which goes to its goal instead of jumping there.
final class Glide {
    private(set) var goal: Double
    private var far = 0.0
    private var v = 0.0
    private var began = 0.0
    private var way: Motion?
    private let close: Double

    init(_ v: Double, _ close: Double = 0.002) {
        goal = v
        self.close = close
    }

    var now: Double {
        guard let m = way else { return goal }
        let t = Beat.now - began
        if m.over(t, far, v, close) {
            way = nil
            return goal
        }
        Beat.busy = true
        return goal + m.rest(t, far, v)
    }

    var moves: Bool { way != nil }

    var speed: Double {
        guard let m = way else { return 0 }
        return m.speed(Beat.now - began, far, v)
    }

    func go(_ to: Double, _ m: Motion?) {
        if to == goal && (way != nil || m == nil) { return }
        throwTo(to, m, speed)
    }

    /// Goes there with a speed it already has, as something which a finger lets go.
    func throwTo(_ to: Double, _ m: Motion?, _ speed: Double) {
        let at = now
        goal = to
        guard let m = m else {
            way = nil
            return
        }
        far = at - to
        v = speed
        began = Beat.now
        way = m
        Beat.busy = true
    }

    /// The goal itself has jumped: what is left of the way stays as it is.
    func follow(_ to: Double) { goal = to }

    func set(_ v: Double) {
        goal = v
        way = nil
    }
}
