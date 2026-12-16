// swift-tools-version: 5.9
import PackageDescription

let package = Package(
    name: "SkayberLauncher",
    platforms: [.iOS(.v16)],
    products: [.library(name: "SkayberLauncher", targets: ["SkayberLauncher"])],
    targets: [.target(name: "SkayberLauncher", path: "Sources/SkayberLauncher")]
)
