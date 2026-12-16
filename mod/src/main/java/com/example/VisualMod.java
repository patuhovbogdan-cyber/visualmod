private static final class VisualMenuScreen extends Screen {
        private int category = 0; // 0 = All, 1 = Combat, 2 = Visuals, 3 = HUD, 4 = Misc & Configs
        private int scrollY = 0;
        private int popupScrollY = 0;
        private final List<int[]> catRects = new ArrayList<>();
        private final List<ToggleEntry> entries = new ArrayList<>();
        private final List<SettingRow> rows = new ArrayList<>();
        private String openFeature = null;
        private int[] popupRect = null;
        private SettingRow dragRow = null;
        private boolean leftWasDown = isLeftDown(Minecraft.getInstance());
        private boolean rightWasDown = isRightDown(Minecraft.getInstance());
        private final List<int[]> slotHits = new ArrayList<>();
        private int confirmDelSlot = -1;
        private long confirmDelAt = 0L;
        private String cfgMsg = "";
        private long cfgMsgAt = 0L;

        private VisualMenuScreen() {
            super(Component.literal("Click GUI"));
        }

        @Override
        public boolean isPauseScreen() {
            return false;
        }

        private void flash(String text) {
            cfgMsg = text;
            cfgMsgAt = System.currentTimeMillis();
        }

        private int entryCategory(String id) {
            switch (id) {
                case "trigger":
                case "hitbox":
                    return 1; // Combat
                case "fullbright":
                case "hand":
                case "zoom":
                case "perf":
                case "tweaks":
                case "world":
                    return 2; // Visuals
                case "hud":
                case "pills":
                case "compass":
                case "modules":
                case "armor":
                case "target":
                case "potions":
                case "keys":
                    return 3; // HUD
                default:
                    return 4; // Misc & Configs
            }
        }

        private void addIfMatches(List<ToggleEntry> target, ToggleEntry entry, String id) {
            if (category == 0 || entryCategory(id) == category) {
                target.add(entry);
            }
        }

        private void rebuildEntries() {
            entries.clear();
            Minecraft mc = Minecraft.getInstance();

            addIfMatches(entries, new ToggleEntry("TriggerBot", triggerBot, VisualMod::toggleTriggerBot, "trigger"), "trigger");
            addIfMatches(entries, new ToggleEntry("Hitbox Customizer", hitboxCustomizer, VisualMod::toggleHitbox, "hitbox"), "hitbox");

            addIfMatches(entries, new ToggleEntry("Full Bright", fullbright, VisualMod::toggleFullbright, "fullbright"), "fullbright");
            addIfMatches(entries, new ToggleEntry("Custom Hand",
                mc.options.mainHand().get() == HumanoidArm.LEFT, VisualMod::toggleCustomHand, "hand"), "hand");
            addIfMatches(entries, new ToggleEntry("Zoom", zoomEnabled, VisualMod::toggleZoom, "zoom"), "zoom");
            addIfMatches(entries, new ToggleEntry("Performance Boost", performanceBoost, VisualMod::togglePerformance, "perf"), "perf");
            addIfMatches(entries, new ToggleEntry("Render Tweaks", renderTweaks, VisualMod::toggleRenderTweaks, "tweaks"), "tweaks");
            addIfMatches(entries, new ToggleEntry("World Tweaks", worldTweaks, VisualMod::toggleWorldTweaks, "world"), "world");

            addIfMatches(entries, new ToggleEntry("HUD Master", hud, VisualMod::toggleHudMaster, "hud"), "hud");
            addIfMatches(entries, new ToggleEntry("Pills (FPS / Coords)", showPills, VisualMod::togglePills, "pills"), "pills");
            addIfMatches(entries, new ToggleEntry("Compass", showCompass, VisualMod::toggleCompass, "compass"), "compass");
            addIfMatches(entries, new ToggleEntry("Modules List", showModules, VisualMod::toggleModules, "modules"), "modules");
            addIfMatches(entries, new ToggleEntry("Armor Durability", showArmor, VisualMod::toggleArmor, "armor"), "armor");
            addIfMatches(entries, new ToggleEntry("Target HUD", showTargetHud, VisualMod::toggleTargetHud, "target"), "target");
            addIfMatches(entries, new ToggleEntry("Potions HUD", showPotions, VisualMod::togglePotions, "potions"), "potions");
            addIfMatches(entries, new ToggleEntry("Keystrokes", keystrokes, VisualMod::toggleKeystrokes, "keys"), "keys");

            addIfMatches(entries, new ToggleEntry("Click Pearl", clickPearl, VisualMod::toggleClickPearl, "pearl"), "pearl");
            addIfMatches(entries, new ToggleEntry("Item Swap", itemSwap, VisualMod::toggleItemSwap, "swap"), "swap");
            addIfMatches(entries, new ToggleEntry("Binds Menu (R-Ctrl)", false, VisualMod::openBinds, "binds"), "binds");
            addIfMatches(entries, new ToggleEntry("Move HUD Editor", false, VisualMod::openHudEditor, "hudedit"), "hudedit");
            addIfMatches(entries, new ToggleEntry("Reset HUD Offsets", false, VisualMod::resetHudOffsets, "reset_hud"), "reset_hud");
            addIfMatches(entries, new ToggleEntry("Reset All Settings", false, VisualMod::resetAllSettings, "reset_cfg"), "reset_cfg");
            addIfMatches(entries, new ToggleEntry("Disable All Visuals", false, VisualMod::disableAllVisuals, "disable_vis"), "disable_vis");
        }

        private void cfgButton(GuiGraphicsExtractor g, Font font, int x, int y, int w, int h,
                               String label, boolean enabled, int mx, int my) {
            boolean hov = enabled && mx >= x && mx <= x + w && my >= y && my <= y + h;
            int bg = !enabled ? 0xFF201F29 : (hov ? accA() : 0xFF2D2B38);
            roundRect(g, x, y, w, h, 4, bg);
            int col = !enabled ? 0xFF4B4958 : (hov ? DARK : WHITE);
            g.text(font, label, x + (w - font.width(label)) / 2, y + (h - 9) / 2, col, false);
        }

        private void drawConfigSlots(GuiGraphicsExtractor g, Font font, int x0, int y0, int totalW,
                                     int mouseX, int mouseY) {
            slotHits.clear();
            if (confirmDelSlot >= 0 && System.currentTimeMillis() - confirmDelAt > 3000L) {
                confirmDelSlot = -1;
            }
            int gapX = 12;
            int gapY = 8;
            int cardH = 40;
            int cardW = (totalW - gapX) / 2;
            for (int i = 0; i < CONFIG_SLOTS; i++) {
                int slot = i + 1;
                int cx = x0 + (i % 2) * (cardW + gapX);
                int cy = y0 + (i / 2) * (cardH + gapY);
                boolean exists = configExists(slot);

                roundRect(g, cx, cy, cardW, cardH, 6, CARD_BG);
                if (exists) {
                    g.fill(cx + 1, cy + 7, cx + 3, cy + cardH - 7, accA());
                }
                g.text(font, "Config " + slot, cx + 10, cy + 7, exists ? WHITE : GRAY, false);
                g.text(font, exists ? configDate(slot) : "Empty", cx + 10, cy + 23, GRAY, false);

                int bw = 34;
                int bh = 16;
                int by = cy + (cardH - bh) / 2;
                int xDel = cx + cardW - 8 - bw;
                int xLoad = xDel - 6 - bw;
                int xSave = xLoad - 6 - bw;

                cfgButton(g, font, xSave, by, bw, bh, "Save", true, mouseX, mouseY);
                cfgButton(g, font, xLoad, by, bw, bh, "Load", exists, mouseX, mouseY);
                cfgButton(g, font, xDel, by, bw, bh, confirmDelSlot == slot ? "Sure?" : "Del", exists, mouseX, mouseY);

                slotHits.add(new int[] {xSave, by, bw, bh, slot, 0});
                if (exists) {
                    slotHits.add(new int[] {xLoad, by, bw, bh, slot, 1});
                    slotHits.add(new int[] {xDel, by, bw, bh, slot, 2});
                }
            }
        }

        private void runSlotAction(int slot, int action) {
            if (action == 0) {
                confirmDelSlot = -1;
                flash(saveConfig(slot) ? "Config " + slot + " saved" : "Config " + slot + ": save failed");
            } else if (action == 1) {
                confirmDelSlot = -1;
                flash(loadConfig(slot) ? "Config " + slot + " loaded" : "Config " + slot + ": load failed");
            } else if (confirmDelSlot == slot) {
                deleteConfig(slot);
                confirmDelSlot = -1;
                flash("Config " + slot + " deleted");
            } else {
                confirmDelSlot = slot;
                confirmDelAt = System.currentTimeMillis();
            }
        }

        @Override
        public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
            super.extractRenderState(g, mouseX, mouseY, delta);
            lastMouseX = mouseX;
            lastMouseY = mouseY;
            rebuildEntries();
            rows.clear();
            popupRect = null;
            slotHits.clear();

            Font font = minecraft.font;
            int sw = width;
            int sh = height;

            int cols = 2;
            int cardH = 26;
            int gapY = 8;
            int panelW = Math.min(sw - 24, 540);
            int panelH = Math.min(sh - 24, 340);
            int px = (sw - panelW) / 2;
            int py = (sh - panelH) / 2;

            roundRect(g, px, py, panelW, panelH, 8, MENU_BG);
            frame(g, px, py, px + panelW, py + panelH, 1, CARD_BORDER);

            int headerY = py + 11;
            int accent = pulse(0);
            for (int row = 0; row < 9; row++) {
                int half = 4 - Math.abs(row - 4);
                g.fill(px + 18 - half, headerY + row, px + 18 + half + 1, headerY + row + 1, accent);
            }

            catRects.clear();
            String[] cats = {"All", "Combat", "Visuals", "HUD", "Configs"};
            int tx = px + 34;
            for (int i = 0; i < cats.length; i++) {
                int w = font.width(cats[i]) + 12;
                boolean active = category == i;
                int pillBg = active ? trackOn() : 0xFF1D1C26;
                roundRect(g, tx, headerY - 2, w, 15, 5, pillBg);
                if (active) {
                    frame(g, tx, headerY - 2, tx + w, headerY + 13, 1, accA());
                }
                g.text(font, cats[i], tx + 6, headerY + 1, active ? WHITE : GRAY, false);
                catRects.add(new int[] {tx, headerY - 2, w, 15, i});
                tx += w + 8;
            }

            int gridTop = py + 34;
            int gridBottom = py + panelH - 22;
            int padX = 16;
            int gapX = 12;
            int cardW = (panelW - padX * 2 - gapX) / cols;

            if (category == 4) {
                drawConfigSlots(g, font, px + padX, gridTop, panelW - padX * 2, mouseX, mouseY);
                int actTop = gridTop + 3 * (40 + 8) + 4;
                int maxScroll = Math.max(0, ((entries.size() + cols - 1) / cols) * (cardH + gapY) - (gridBottom - actTop));
                scrollY = Math.max(0, Math.min(maxScroll, scrollY));
                drawModuleGrid(g, font, px + padX, actTop, gridBottom, cardW, gapX, cardH, gapY, mouseX, mouseY, scrollY);
            } else {
                int totalRows = Math.max(1, (entries.size() + cols - 1) / cols);
                int contentH = totalRows * (cardH + gapY);
                int availH = gridBottom - gridTop;
                int maxScroll = Math.max(0, contentH - availH);
                scrollY = Math.max(0, Math.min(maxScroll, scrollY));
                drawModuleGrid(g, font, px + padX, gridTop, gridBottom, cardW, gapX, cardH, gapY, mouseX, mouseY, scrollY);
            }

            boolean recentMsg = category == 4 && System.currentTimeMillis() - cfgMsgAt < 3000L;
            String footer = recentMsg
                ? cfgMsg
                : "LMB toggle   |   RMB settings   |   Wheel scroll   |   Binds: R-Ctrl   |   clicks: " + clickEvents;
            g.text(font, footer, px + 16, py + panelH - 14, recentMsg ? GREEN : GRAY, false);

            drawPopup(g, font, px, py, panelW, panelH, mouseX, mouseY);

            if (dragRow != null) {
                if (isLeftDown(minecraft)) {
                    setSliderFromX(dragRow, mouseX);
                } else {
                    dragRow = null;
                }
            }

            boolean down = isLeftDown(minecraft);
            if (down && !leftWasDown) {
                handleClickAt(mouseX, mouseY, 0);
            }
            leftWasDown = down;
            boolean rdown = isRightDown(minecraft);
            if (rdown && !rightWasDown) {
                handleClickAt(mouseX, mouseY, 1);
            }
            rightWasDown = rdown;
        }

        private void drawModuleGrid(GuiGraphicsExtractor g, Font font, int x0, int topY, int bottomY,
                                    int cardW, int gapX, int cardH, int gapY,
                                    int mouseX, int mouseY, int curScroll) {
            for (int i = 0; i < entries.size(); i++) {
                ToggleEntry entry = entries.get(i);
                int col = i % colsOrOne();
                int row = i / colsOrOne();
                int cx = x0 + col * (cardW + gapX);
                int cy = topY + row * (cardH + gapY) - curScroll;

                if (cy + cardH < topY || cy > bottomY) {
                    entry.x = -9999;
                    entry.y = -9999;
                    entry.w = 0;
                    entry.h = 0;
                    continue;
                }

                entry.x = cx;
                entry.y = cy;
                entry.w = cardW;
                entry.h = cardH;

                boolean hovered = mouseX >= cx && mouseX <= cx + cardW && mouseY >= cy && mouseY <= cy + cardH;
                boolean isOpen = entry.featureId != null && entry.featureId.equals(openFeature);
                roundRect(g, cx, cy, cardW, cardH, 6, CARD_BG);
                if (hovered || isOpen) {
                    frame(g, cx, cy, cx + cardW, cy + cardH, 1, accA());
                }

                int labelColor = entry.enabled || hovered ? WHITE : GRAY;
                g.text(font, entry.title, cx + 11, cy + 9, labelColor, false);

                if (entry.featureId != null) {
                    int dotsX = cx + cardW - 45;
                    int dotsY = cy + cardH / 2;
                    int dotCol = isOpen ? accA() : GRAY;
                    for (int d = -3; d <= 3; d += 3) {
                        g.fill(dotsX + d, dotsY, dotsX + d + 2, dotsY + 2, dotCol);
                    }
                }

                int swW = 24;
                int swH = 12;
                int swX = cx + cardW - 30;
                int swY = cy + (cardH - swH) / 2;
                roundRect(g, swX, swY, swW, swH, swH / 2, entry.enabled ? trackOn() : TOGGLE_OFF_TRACK);
                int knobX = entry.enabled ? (swX + swW - swH + 1) : (swX + 1);
                roundRect(g, knobX, swY + 1, swH - 2, swH - 2, (swH - 2) / 2,
                    entry.enabled ? accA() : TOGGLE_OFF_KNOB);
            }
        }

        private int colsOrOne() {
            return 2;
        }

        private void drawPopup(GuiGraphicsExtractor g, Font font, int panelX, int panelY, int panelW, int panelH,
                               int mouseX, int mouseY) {
            if (openFeature == null) return;
            List<Setting> list = FEATURE_SETTINGS.get(openFeature);
            ToggleEntry anchor = null;
            for (ToggleEntry e : entries) {
                if (openFeature.equals(e.featureId) && e.w > 0) {
                    anchor = e;
                    break;
                }
            }
            if (list == null || list.isEmpty() || anchor == null) {
                openFeature = null;
                return;
            }

            boolean hint = "pearl".equals(openFeature) || "swap".equals(openFeature);
            int totalListH = 0;
            for (Setting s : list) {
                totalListH += (s.type == Setting.SLIDER) ? 28 : 21;
            }
            if (hint) totalListH += 16;

            int pw = 246;
            int maxPopupH = Math.min(panelH - 24, 240);
            int ph = Math.min(maxPopupH, 26 + Math.min(totalListH, maxPopupH - 32) + 8);
            int maxScroll = Math.max(0, totalListH - (ph - 34));
            popupScrollY = Math.max(0, Math.min(maxScroll, popupScrollY));

            int px = Math.max(panelX + 8, Math.min(anchor.x, panelX + panelW - pw - 8));
            int py = anchor.y + anchor.h + 4;
            if (py + ph > panelY + panelH - 18) {
                py = Math.max(panelY + 8, anchor.y - ph - 4);
            }
            popupRect = new int[] {px, py, pw, ph};

            roundRect(g, px, py, pw, ph, 8, 0xF815141C);
            frame(g, px, py, px + pw, py + ph, 1, accA());
            g.text(font, anchor.title + " settings", px + 12, py + 8, WHITE, false);
            g.fill(px + 10, py + 21, px + pw - 10, py + 22, 0x26FFFFFF);

            int ry = py + 25 - popupScrollY;
            int clipTop = py + 23;
            int clipBot = py + ph - 6;

            for (Setting s : list) {
                int rh = (s.type == Setting.SLIDER) ? 28 : 21;
                if (ry + rh >= clipTop && ry <= clipBot) {
                    SettingRow r = new SettingRow(s);
                    r.x = px;
                    r.y = ry;
                    r.w = pw;
                    r.h = rh;
                    rows.add(r);

                    boolean hov = mouseX >= px && mouseX <= px + pw && mouseY >= ry && mouseY < ry + rh;
                    if (hov) {
                        g.fill(px + 4, ry, px + pw - 4, ry + rh, 0x16FFFFFF);
                    }
                    g.text(font, s.label, px + 12, ry + 6, hov ? WHITE : GRAY, false);

                    if (s.type == Setting.SLIDER) {
                        String v = s.display();
                        g.text(font, v, px + pw - 12 - font.width(v), ry + 6, accA(), false);
                        int trackX = px + 12;
                        int trackW = pw - 24;
                        int ty = ry + 19;
                        r.trackX = trackX;
                        r.trackW = trackW;
                        g.fill(trackX, ty, trackX + trackW, ty + 3, 0x33FFFFFF);
                        double frac = (s.value - s.min) / (double) Math.max(1, s.max - s.min);
                        int fw = (int) (trackW * frac);
                        g.fill(trackX, ty, trackX + fw, ty + 3, accA());
                        g.fill(trackX + fw - 2, ty - 2, trackX + fw + 2, ty + 5, WHITE);
                    } else if (s.type == Setting.CHOICE) {
                        String v = "< " + s.display() + " >";
                        g.text(font, v, px + pw - 12 - font.width(v), ry + 6, accA(), false);
                    } else {
                        boolean on = s.value == 1;
                        int swW = 24;
                        int swH = 12;
                        int swX = px + pw - 12 - swW;
                        int swY = ry + (rh - swH) / 2;
                        roundRect(g, swX, swY, swW, swH, swH / 2, on ? trackOn() : TOGGLE_OFF_TRACK);
                        int knobX = on ? (swX + swW - swH + 1) : (swX + 1);
                        roundRect(g, knobX, swY + 1, swH - 2, swH - 2, (swH - 2) / 2, on ? accA() : TOGGLE_OFF_KNOB);
                    }
                }
                ry += rh;
            }

            if (hint && ry >= clipTop && ry + 10 <= clipBot) {
                g.text(font, "Bind key in Binds menu (Right Ctrl)", px + 12, ry + 4, GRAY, false);
            }
        }

        private void setSliderFromX(SettingRow row, int mx) {
            double frac = (mx - row.trackX) / (double) Math.max(1, row.trackW);
            frac = Math.max(0.0, Math.min(1.0, frac));
            int v = row.s.min + (int) Math.round(frac * (row.s.max - row.s.min));
            if (v != row.s.value) {
                row.s.value = v;
                onSettingChanged(openFeature);
            }
        }

        private void handleSettingClick(SettingRow row, int mx, int button) {
            Setting s = row.s;
            if (s.type == Setting.SLIDER) {
                if (button == 1) {
                    s.value = s.def;
                    onSettingChanged(openFeature);
                } else {
                    dragRow = row;
                    setSliderFromX(row, mx);
                }
                return;
            }
            if (debounce()) return;
            if (s.type == Setting.CHOICE) {
                int n = s.max + 1;
                s.value = (s.value + (button == 1 ? n - 1 : 1)) % n;
            } else {
                s.value = 1 - s.value;
            }
            onSettingChanged(openFeature);
        }

        @Override
        public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollYDelta) {
            int step = (int) Math.signum(scrollYDelta) * 18;
            if (step == 0) return super.mouseScrolled(mouseX, mouseY, scrollX, scrollYDelta);
            if (popupRect != null && mouseX >= popupRect[0] && mouseX <= popupRect[0] + popupRect[2]
                && mouseY >= popupRect[1] && mouseY <= popupRect[1] + popupRect[3]) {
                popupScrollY = Math.max(0, popupScrollY - step);
                return true;
            }
            scrollY = Math.max(0, scrollY - step);
            return true;
        }

        @Override
        public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
            clickEvents++;
            int button = event.button();
            if (handleClickAt(lastMouseX, lastMouseY, button)) return true;
            return super.mouseClicked(event, doubleClick);
        }

        private boolean handleClickAt(int mx, int my, int button) {
            if (popupRect != null && mx >= popupRect[0] && mx <= popupRect[0] + popupRect[2]
                && my >= popupRect[1] && my <= popupRect[1] + popupRect[3]) {
                for (SettingRow r : rows) {
                    if (my >= r.y && my < r.y + r.h) {
                        handleSettingClick(r, mx, button);
                        break;
                    }
                }
                return true;
            }

            for (int[] r : catRects) {
                if (mx >= r[0] && mx <= r[0] + r[2] && my >= r[1] && my <= r[1] + r[3]) {
                    if (!debounce()) {
                        category = r[4];
                        scrollY = 0;
                        popupScrollY = 0;
                        openFeature = null;
                    }
                    return true;
                }
            }

            if (category == 4) {
                for (int[] hit : slotHits) {
                    if (mx >= hit[0] && mx <= hit[0] + hit[2] && my >= hit[1] && my <= hit[1] + hit[3]) {
                        if (debounce()) return true;
                        runSlotAction(hit[4], hit[5]);
                        return true;
                    }
                }
            }

            for (ToggleEntry entry : entries) {
                if (entry.w > 0 && mx >= entry.x && mx <= entry.x + entry.w
                    && my >= entry.y && my <= entry.y + entry.h) {
                    if (debounce()) return true;
                    if (button == 1) {
                        if (entry.featureId != null) {
                            popupScrollY = 0;
                            openFeature = entry.featureId.equals(openFeature) ? null : entry.featureId;
                        }
                    } else {
                        entry.onToggle.run();
                    }
                    return true;
                }
            }

            if (openFeature != null) {
                openFeature = null;
            }
            return false;
        }

        private boolean debounce() {
            long now = System.currentTimeMillis();
            if (now - lastClickTimeMs < 220) return true;
            lastClickTimeMs = now;
            return false;
        }
    }
