import SwiftUI

struct LauncherHomeView: View {
    @State private var selectedSection: LauncherSection = .home

    var body: some View {
        ZStack {
            Color(red: 0.035, green: 0.035, blue: 0.045).ignoresSafeArea()
            VStack(spacing: 22) {
                HStack(spacing: 12) {
                    Image(systemName: "gamecontroller.fill")
                        .font(.system(size: 30, weight: .bold))
                        .foregroundStyle(.red)
                    VStack(alignment: .leading, spacing: 2) {
                        Text("SKAYBER")
                            .font(.system(size: 23, weight: .black, design: .rounded))
                            .tracking(2)
                        Text("LAUNCHER · iOS PORT")
                            .font(.system(size: 10, weight: .semibold))
                            .tracking(2)
                            .foregroundStyle(.secondary)
                    }
                    Spacer()
                }

                VStack(spacing: 12) {
                    Image(systemName: "hammer.fill")
                        .font(.system(size: 38))
                        .foregroundStyle(.red)
                    Text("iOS version is under development")
                        .font(.title3.bold())
                        .multilineTextAlignment(.center)
                    Text("This is the initial iPhone interface scaffold. The Minecraft Java runtime has not been ported yet.")
                        .font(.footnote)
                        .foregroundStyle(.secondary)
                        .multilineTextAlignment(.center)
                }
                .padding(24)
                .frame(maxWidth: .infinity)
                .background(Color.white.opacity(0.06), in: RoundedRectangle(cornerRadius: 22))

                HStack(spacing: 10) {
                    statusCard(title: "Launcher UI", value: "Scaffold")
                    statusCard(title: "Java runtime", value: "Not ported")
                }
                Spacer()
                Text("SKAYBER LAUNCHER")
                    .font(.caption2.weight(.bold))
                    .tracking(2)
                    .foregroundStyle(.white.opacity(0.35))
            }
            .padding(22)
        }
    }

    private func statusCard(title: String, value: String) -> some View {
        VStack(alignment: .leading, spacing: 8) {
            Text(title).font(.caption).foregroundStyle(.secondary)
            Text(value).font(.headline)
        }
        .frame(maxWidth: .infinity, alignment: .leading)
        .padding(16)
        .background(Color.white.opacity(0.06), in: RoundedRectangle(cornerRadius: 16))
    }
}

private enum LauncherSection {
    case home
}
