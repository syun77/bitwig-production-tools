// swift-tools-version: 5.9
import PackageDescription

let package = Package(
  name: "Companion", platforms: [.macOS(.v13)],
  targets: [
    .executableTarget(name: "Companion"),
    .testTarget(name: "CompanionTests", dependencies: ["Companion"]),
  ])
