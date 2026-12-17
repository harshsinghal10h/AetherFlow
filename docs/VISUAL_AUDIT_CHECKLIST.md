# Visual review

Use the smallest phone first. Repeat in landscape, with large text and a wide display. Repeat on API 29, 31 and 35. Record device evidence separately.

- Check the clock and top edge against the cutout. Verify tabular time, restrained tracking and a single visual focal point.
- Check the 4 dp spacing scale and 8 dp group rhythm. Nested radii use the outer radius minus the inset, with a 4 dp floor.
- Compare dark, light and black with a bright photo and dark wallpaper. Verify 4.5 to 1 text contrast. Watch for double refraction, halos, clipped edges and reversed highlights.
- Scrub from either edge. Drag past the endpoints. Verify selected letters, haptic boundaries, accessible labels and release behavior.
- Play, pause, seek and disconnect a session. Check long titles and missing artwork.
- Check notification privacy, a work profile being paused and permission denial. Confirm no placeholder content.
- Check the keyboard with a long query. Test Back, Home, resizing and process recreation.
- Disable animation and turn on battery saver. Verify that feedback still communicates selection.

## Observations from 0.2.0

Android 15 Robolectric renders use a 412 × 892 dp phone and test-only launcher entries. Flow, the drawer, Theme Studio, a folder, a dock and drawer groups were inspected together. The clock, rail and home controls fit. The search field, bottom group tabs and folder page labels were visible. Some horizontally scrolling settings deliberately show part of the next option. The folder preview uses very small glyphs. Verify them on the target display before relying on icon-only navigation. The test renders in this archive contain no user data. GPU refraction and physical hinge behavior have not been measured.

The expanded suite also renders Android 10 at 360 × 740 dp and Android 15 at 800 × 720 dp. The smaller render shows all six sample favorites above the bottom actions. The wider render shows Calendar and Camera in separate columns with the alphabet along the edge. The wide test uses sample apps with no icon bitmap. The letter fallback is visible. A direct Canvas-to-Flow change originally failed during Compose insertion. Recreating the workspace when its layout mode or width class changes resolved the failure in this test.
