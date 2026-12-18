import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';

import 'app_state.dart';
import 'features/assets/asset_detail.dart';
import 'features/assets/asset_list.dart';
import 'features/auth/login_screen.dart';
import 'features/common.dart';
import 'features/home/home_screen.dart';
import 'features/more/alerts_screen.dart';
import 'features/manage/more_screen.dart';
import 'features/scan/scan_screen.dart';
import 'l10n/app_localizations.dart';

void main() => runApp(const ProviderScope(child: AssetCareApp()));

final routerProvider = Provider<GoRouter>((ref) => GoRouter(routes: [
      // Branches are built only when visited, so the camera starts with the scan tab.
      ShellRoute(
        builder: (context, state, child) {
          const paths = ['/', '/assets', '/scan', '/activity', '/profile'];
          return Scaffold(
            body: child,
            bottomNavigationBar: NavigationBar(
              // An asset's own page belongs to the Assets tab.
              selectedIndex: state.uri.path.startsWith('/assets/') ? 1 : paths.indexOf(state.uri.path).clamp(0, 4),
              onDestinationSelected: (i) => context.go(paths[i]),
              destinations: [
                NavigationDestination(icon: const Icon(Icons.home_outlined), label: context.t.home),
                NavigationDestination(icon: const Icon(Icons.inventory_2_outlined), label: context.t.assets),
                NavigationDestination(icon: const Icon(Icons.qr_code_scanner, size: 34), label: context.t.scan),
                NavigationDestination(icon: const Icon(Icons.notifications_outlined), label: context.t.activity),
                NavigationDestination(icon: const Icon(Icons.person_outline), label: context.t.profile),
              ],
            ),
          );
        },
        routes: [
          GoRoute(path: '/', builder: (_, _) => const HomeScreen()),
          GoRoute(path: '/assets', builder: (_, _) => const AssetList()),
          GoRoute(path: '/scan', builder: (_, _) => const ScanScreen()),
          GoRoute(path: '/activity', builder: (_, _) => const AlertsScreen()),
          GoRoute(path: '/profile', builder: (_, _) => const MoreScreen()),
          GoRoute(path: '/assets/:id', builder: (_, state) => AssetDetail(state.pathParameters['id']!)),
        ],
      ),
    ]));

class AssetCareApp extends ConsumerWidget {
  const AssetCareApp({super.key});

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final session = ref.watch(sessionProvider);
    final language = ref.watch(languageProvider);
    final display = ref.watch(displayProvider);
    ThemeData themed(Brightness brightness) {
      final light = brightness == Brightness.light;
      return ThemeData(
        colorScheme: ColorScheme.fromSeed(
            brightness: brightness,
            seedColor: const Color(0xFF0F766E),
            primary: light ? const Color(0xFF13294B) : null,
            secondary: light ? const Color(0xFF0F766E) : null),
        scaffoldBackgroundColor: light ? const Color(0xFFF7F7F4) : null,
        inputDecorationTheme: const InputDecorationTheme(border: OutlineInputBorder()),
      );
    }

    final mode = switch (display.theme) { 'LIGHT' => ThemeMode.light, 'DARK' => ThemeMode.dark, _ => ThemeMode.system };
    Widget accessible(BuildContext context, Widget? child) {
      final media = MediaQuery.of(context);
      return MediaQuery(
        data: media.copyWith(
          // On top of the phone's own text size, not instead of it.
          textScaler: display.largeText ? TextScaler.linear(media.textScaler.scale(1) * 1.2) : media.textScaler,
          disableAnimations: media.disableAnimations || display.reducedMotion,
        ),
        child: child!,
      );
    }

    const delegates = AppLocalizations.localizationsDelegates;
    const locales = AppLocalizations.supportedLocales;
    if (session.value == null) {
      return MaterialApp(
        title: 'AssetCare',
        theme: themed(Brightness.light),
        darkTheme: themed(Brightness.dark),
        themeMode: mode,
        builder: accessible,
        locale: language,
        localizationsDelegates: delegates,
        supportedLocales: locales,
        home: session.isLoading ? const Scaffold(body: Center(child: CircularProgressIndicator())) : const LoginScreen(),
      );
    }
    return MaterialApp.router(
      title: 'AssetCare',
      theme: themed(Brightness.light),
      darkTheme: themed(Brightness.dark),
      themeMode: mode,
      builder: accessible,
      locale: language,
      localizationsDelegates: delegates,
      supportedLocales: locales,
      routerConfig: ref.watch(routerProvider),
    );
  }
}
