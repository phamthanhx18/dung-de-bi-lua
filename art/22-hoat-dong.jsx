// Tranh minh họa nhỏ cho hoạt động diễn ra ngoài phòng (cảnh tua giờ). Chạy qua COM:
//   $ai = New-Object -ComObject Illustrator.Application; $ai.DoJavaScript((Get-Content -Raw -Encoding UTF8 art/22-hoat-dong.jsx))
// Mở art/00-quy-chuan.ait, vẽ từng tranh 640×400, lưu thành art/22-hoat-dong-<tên>.ai (file mới, không ghi đè file cũ),
// xuất PNG 960×600 vào art/export/hoat-dong/ (bước sau đổi sang WebP bằng ffmpeg).
// Nhân vật dùng lại đúng bìa đứng đã có (art/export/bia-dung/) để khớp ngoại hình trong cảnh 3D.
(function () {
  var REPO = "C:/Users/Dell/Documents/Github/dung-de-bi-lua/";
  var TEMPLATE = REPO + "art/00-quy-chuan.ait";
  var BIA = REPO + "art/export/bia-dung/";
  var OUT = REPO + "art/export/hoat-dong/";
  var W = 640, H = 400;
  var INK = "#1E1B18", NGA1 = "#FBF5EA", NGA2 = "#F2E8D5", NGA3 = "#D9CBB0", NAVY = "#1F3A8A", NAVY3 = "#4A6BC4",
    Y1 = "#F7D37A", Y2 = "#F2B544", GO1 = "#C49464", GO2 = "#A8774A", GO3 = "#7A5233", LA = "#5E8C5A",
    CHI = "#4A443D";
  var D;

  function C(hex) { var c = new RGBColor(); c.red = parseInt(hex.substr(1, 2), 16); c.green = parseInt(hex.substr(3, 2), 16); c.blue = parseInt(hex.substr(5, 2), 16); return c; }
  function style(p, fill, stroke, sw) {
    if (fill) { p.filled = true; p.fillColor = C(fill); } else p.filled = false;
    if (stroke) { p.stroked = true; p.strokeColor = C(stroke); p.strokeWidth = sw || 4; p.strokeJoin = StrokeJoin.ROUNDENDJOIN; p.strokeCap = StrokeCap.ROUNDENDCAP; }
    else p.stroked = false;
    return p;
  }
  function rect(x, y, w, h, fill, stroke, sw) { return style(D.pathItems.rectangle(H - y, x, w, h), fill, stroke, sw); }
  function rr(x, y, w, h, r, fill, stroke, sw) { return style(D.pathItems.roundedRectangle(H - y, x, w, h, r, r), fill, stroke, sw); }
  function ell(cx, cy, rx, ry, fill, stroke, sw) { return style(D.pathItems.ellipse(H - (cy - ry), cx - rx, 2 * rx, 2 * ry), fill, stroke, sw); }
  function poly(pts, fill, stroke, sw, open) {
    var p = D.pathItems.add(), a = [];
    for (var i = 0; i < pts.length; i++) a.push([pts[i][0], H - pts[i][1]]);
    p.setEntirePath(a); p.closed = !open; return style(p, fill, stroke, sw);
  }
  function place(file, cx, bottom, height) {
    var p = D.placedItems.add(); p.file = new File(BIA + file);
    var k = height / p.height; p.height = height; p.width = p.width * k;
    p.left = cx - p.width / 2; p.top = H - (bottom - height); p.embed();
  }
  function begin() {
    D = app.open(new File(TEMPLATE));
    D.artboards[0].artboardRect = [0, H, W, 0];
    for (var i = 0; i < D.layers.length; i++) D.layers[i].visible = false;
    var L = D.layers.add(); L.name = "hoat-dong"; L.visible = true;
  }
  function finish(name) {
    rr(4, 4, W - 8, H - 8, 24, null, INK, 8);
    var o = new IllustratorSaveOptions(); o.pdfCompatible = true;
    D.saveAs(new File(REPO + "art/22-hoat-dong-" + name + ".ai"), o);
    var e = new ExportOptionsPNG24(); e.transparency = true; e.artBoardClipping = true; e.antiAliasing = true;
    e.horizontalScale = 150; e.verticalScale = 150;
    D.exportFile(new File(OUT + name + ".png"), ExportType.PNG24, e);
    D.close(SaveOptions.DONOTSAVECHANGES);
  }

  // Quán cơm bụi đầu hẻm: mái bạt sọc, bảng chữ, nồi cơm, bàn nhựa phía trước; nhân vật ngồi sau bàn.
  function comBui(figure) {
    begin();
    rect(0, 0, W, H, NGA2);
    rect(0, 250, W, 150, NGA3);
    // Mái bạt sọc xanh mực / ngà
    for (var i = 0; i < 8; i++) rect(i * 80, 0, 80, 56, i % 2 ? NGA1 : NAVY, INK, 4);
    for (var j = 0; j < 8; j++) poly([[j * 80, 56], [j * 80 + 80, 56], [j * 80 + 40, 80]], j % 2 ? NGA1 : NAVY, INK, 4);
    // Bảng chữ treo
    rr(20, 100, 150, 56, 12, Y2, INK, 4);
    var t = D.textFrames.pointText([95, H - 138]); t.contents = "CƠM BỤI";
    t.textRange.characterAttributes.textFont = app.textFonts.getByName("Baloo2-Bold");
    t.textRange.characterAttributes.size = 28; t.textRange.characterAttributes.fillColor = C(INK);
    t.textRange.paragraphAttributes.justification = Justification.CENTER;
    // Tủ kính đồ ăn bên phải
    rr(440, 110, 170, 140, 10, NGA1, INK, 4);
    rect(456, 128, 138, 50, Y1, INK, 3);
    rect(456, 186, 138, 50, LA, INK, 3);
    rect(440, 250, 170, 30, GO2, INK, 4);
    // Nhân vật ngồi sau bàn
    place(figure, 300, 470, 420);
    // Bàn nhựa và đồ ăn
    rect(70, 300, 420, 22, NAVY3, INK, 4);
    rect(100, 322, 18, 78, NAVY3, INK, 4);
    rect(442, 322, 18, 78, NAVY3, INK, 4);
    ell(250, 296, 80, 16, NGA1, INK, 4);              // đĩa
    ell(235, 284, 42, 18, NGA1, INK, 3);              // cơm
    ell(285, 287, 22, 10, Y2, INK, 3);                // trứng
    poly([[200, 292], [226, 280], [214, 296]], LA, INK, 3); // rau
    rr(350, 262, 70, 36, 14, NGA1, INK, 4);           // chén canh
    rect(356, 266, 58, 8, Y1);
    poly([[120, 298], [176, 270]], null, GO3, 5, true); // đũa
    poly([[130, 300], [184, 276]], null, GO3, 5, true);
    finish(figure.indexOf("han") === 0 ? "com-bui-han" : "com-bui-khang");
  }

  // Sân thượng: trời, bồn nước, lan can, dây phơi; Hân kẹp áo, chị My đứng chỉ chỗ.
  function phoiDo() {
    begin();
    rect(0, 0, W, H, NGA1);
    ell(560, 70, 34, 34, Y1, INK, 4);
    // Mái nhà xa
    poly([[0, 230], [90, 180], [180, 230]], GO1, INK, 4);
    poly([[150, 230], [250, 170], [350, 230]], NGA3, INK, 4);
    // Sàn và lan can
    rect(0, 250, W, 150, NGA3, INK, 4);
    rect(0, 230, W, 20, NGA2, INK, 4);
    // Dây phơi và áo
    poly([[20, 110], [620, 120]], null, INK, 3, true);
    rect(20, 104, 10, 160, CHI, INK, 3); rect(610, 114, 10, 150, CHI, INK, 3);
    var shirts = [[60, NAVY], [130, Y2], [400, NGA2], [460, NAVY3]];
    for (var i = 0; i < shirts.length; i++) {
      var x = shirts[i][0], y = 112 + x / 60;
      poly([[x, y], [x + 50, y], [x + 62, y + 16], [x + 50, y + 24], [x + 48, y + 66], [x + 2, y + 66], [x, y + 24], [x - 12, y + 16]], shirts[i][1], INK, 3);
      rect(x + 21, y - 6, 8, 12, Y2, INK, 2);
    }
    // Rổ đồ dưới sân
    rr(300, 318, 100, 48, 10, NAVY3, INK, 4);
    ell(330, 316, 26, 10, NGA1, INK, 3); ell(370, 314, 22, 9, Y1, INK, 3);
    place("chi_my_dung.png", 190, 390, 300);
    place("han_dung_binhthuong.png", 520, 390, 300);
    finish("phoi-do-han");
  }

  var done = [];
  try { comBui("khang_dung_binhthuong.png"); done.push("com-bui-khang"); } catch (e) { done.push("ERR khang " + e.line + ": " + e); try { D.close(SaveOptions.DONOTSAVECHANGES); } catch (_) {} }
  try { comBui("han_dung_binhthuong.png"); done.push("com-bui-han"); } catch (e) { done.push("ERR han " + e.line + ": " + e); try { D.close(SaveOptions.DONOTSAVECHANGES); } catch (_) {} }
  try { phoiDo(); done.push("phoi-do-han"); } catch (e) { done.push("ERR phoi " + e.line + ": " + e); try { D.close(SaveOptions.DONOTSAVECHANGES); } catch (_) {} }
  return done.join(" | ");
})();
