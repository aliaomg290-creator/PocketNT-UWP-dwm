#pragma once

namespace uwp {

// Registers AppxManifest.xml (or manages PLM state) and launches UWP apps inside an AppContainer LowBox token.
int run_command(int argc, wchar_t **argv);

}  // namespace uwp
