import SwiftUI

/// Which piece stands for a view.
func make(_ v: View, _ l: Look) -> Piece {
    guard let n = v as? Node else { return BodyPiece(l) }
    if n.of != nil {
        switch n.kind {
        case "padding": return PadPiece(l)
        case "framewidthHeightAlignment": return FramePiece(l)
        case "frameminWidthMaxWidthMinHeightMaxHeightAlignment": return FlexPiece(l)
        case "background", "backgroundView", "overlay": return BackPiece(l)
        case "clipShape": return ClipPiece(l)
        case "shadow": return ShadowPiece(l)
        case "opacity", "hidden": return FadePiece(l)
        case "offset", "scaleEffect", "rotationEffect": return TurnPiece(l)
        case "blurradius", "saturation", "brightness": return FilterPiece(l)
        case "glass": return GlassPiece(l)
        case "aspectRatiocontentMode": return RatioPiece(l)
        case "fixedSize": return FixedPiece(l)
        case "ignoresSafeArea": return EdgePiece(l)
        case "animationvalue": return MovesPiece(l)
        case "onAppearperform", "onDisappearperform", "onChange", "task": return EventPiece(l)
        case "onTapGesture": return TapPiece(l)
        case "onLongPressGesture": return HoldPiece(l)
        case "contextMenumenuItems": return ContextPiece(l)
        case "gesture": return DragPiece(l)
        case "accessibilityLabel": return NamePiece(l)
        case "sheet", "cover", "alert", "dialog": return PresentPiece(l)
        case "fill", "strokelineWidth", "strokeBorderlineWidth", "trimfromTo": return ShapePiece(l)
        default: return Wrap(l)
        }
    }
    if isShape(n.kind) || isStyle(n.kind) { return ShapePiece(l) }
    switch n.kind {
    case "Text": return TextPiece(l)
    case "ImagesystemName": return SymbolPiece(l)
    case "Image", "AsyncImage": return PicturePiece(l)
    case "VStack", "LazyVStack", "Column", "RunV": return StackPiece(l, true)
    case "HStack", "Pack2", "RunH": return StackPiece(l, false)
    case "ZStack", "Pack": return PilePiece(l)
    case "Lay": return LayPiece(l)
    case "Frost": return FrostPiece(l)
    case "SpacerminLength": return SpacerPiece(l)
    case "Divider": return LinePiece(l)
    case "Grid": return GridPiece(l)
    case "GeometryReadercontent": return RoomPiece(l)
    case "ScrollView": return ScrollPiece(l)
    case "ScrollViewReadercontent": return ReaderPiece(l)
    case "TimelineView": return TimePiece(l)
    case "List": return ListPiece(l)
    case "NavigationStack": return NavPiece(l)
    case "TabView": return TabsPiece(l)
    case "Button", "NavigationLink", "Menu", "Linkdestination": return PressPiece(l)
    case "Field": return FieldPiece(l)
    case "Wheel": return WheelPiece(l)
    case "Lyrics": return LyricsPiece(l)
    default: return ControlPiece(l)
    }
}
