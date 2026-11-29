// Con dấu cho bảy nhãn cuối ngày (Title.java). Dùng khuôn của 12-con-dau-bo-sung.ai (không ghi đè file đó):
// mở khuôn, thay hai dòng chữ, co chữ cho vừa khung, lưu thành file nguồn mới 23-con-dau-<ten>.ai,
// rồi đổi chữ thành nét và xuất SVG vào art/export/con-dau/ (màu đổi thành currentColor ở bước sau, bằng PowerShell).
// Chạy: $ai = New-Object -ComObject Illustrator.Application; $ai.DoJavaScript((Get-Content -Raw -Encoding UTF8 <file>))
(function () {
  var ROOT = "C:/Users/Dell/Documents/Github/dung-de-bi-lua/art/";
  var STAMPS = [
    { name: "dinh-bay", lines: ["DÍNH", "BẪY"] },
    { name: "o-an", lines: ["Ở ẨN", "CẢ NGÀY"] },
    { name: "tham-tu", lines: ["THÁM TỬ", "CHỐNG LỪA"] },
    { name: "canh-giac", lines: ["CẢNH GIÁC", "VỪA ĐỦ"] },
    { name: "con-moi", lines: ["CON MỒI", "TIỀM NĂNG"] }
  ];
  var out = [];
  for (var s = 0; s < STAMPS.length; s++) {
    var stamp = STAMPS[s];
    var doc = app.open(new File(ROOT + "12-con-dau-bo-sung.ai"));
    // Khung chữ trong khuôn: [0] dòng dưới, [1] dòng trên.
    var frames = [doc.textFrames[1], doc.textFrames[0]];
    var maxWidth = 0;
    var centers = [];
    for (var f = 0; f < frames.length; f++) {
      var b = frames[f].geometricBounds;
      maxWidth = Math.max(maxWidth, b[2] - b[0]);
      centers.push([(b[0] + b[2]) / 2, (b[1] + b[3]) / 2]);
    }
    for (var k = 0; k < frames.length; k++) {
      var tf = frames[k];
      tf.contents = stamp.lines[k];
      var nb = tf.geometricBounds;
      var width = nb[2] - nb[0];
      var factor = Math.min(1.1, maxWidth / width);
      tf.textRange.characterAttributes.size = tf.textRange.characterAttributes.size * factor;
      nb = tf.geometricBounds;
      tf.translate(centers[k][0] - (nb[0] + nb[2]) / 2, centers[k][1] - (nb[1] + nb[3]) / 2);
    }
    doc.layers[0].name = "con-dau-" + stamp.name;
    doc.artboards[0].name = "con-dau-" + stamp.name;
    doc.saveAs(new File(ROOT + "23-con-dau-" + stamp.name + ".ai"));
    for (var o = doc.textFrames.length - 1; o >= 0; o--) {
      doc.textFrames[o].createOutline();
    }
    var svg = new ExportOptionsSVG();
    svg.embedRasterImages = true;
    svg.fontType = SVGFontType.OUTLINEFONT;
    svg.cssProperties = SVGCSSPropertyLocation.PRESENTATIONATTRIBUTES;
    svg.documentEncoding = SVGDocumentEncoding.UTF8;
    doc.exportFile(new File(ROOT + "export/con-dau/con-dau-" + stamp.name + ".svg"), ExportType.SVG, svg);
    var png = new ExportOptionsPNG24();
    png.artBoardClipping = true;
    png.horizontalScale = 50;
    png.verticalScale = 50;
    doc.exportFile(new File(Folder.temp.fsName + "/con-dau-" + stamp.name + ".png"), ExportType.PNG24, png);
    doc.close(SaveOptions.DONOTSAVECHANGES);
    out.push(stamp.name);
  }
  return out.join(",") + " | xem thử ở " + Folder.temp.fsName;
})();
