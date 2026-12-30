(function () {
  try {
    function meta(prop) {
      var e = document.querySelector('meta[property="' + prop + '"]') || document.querySelector('meta[name="' + prop + '"]');
      return e ? (e.getAttribute('content') || '') : '';
    }
    var out = {};
    out.ogTitle = meta('og:title');
    out.twitterTitle = meta('twitter:title');
    out.ogDescription = meta('og:description');
    out.twitterDescription = meta('twitter:description');
    out.ogImage = meta('og:image');
    out.twitterImage = meta('twitter:image');
    out.documentTitle = document.title || '';
    var arts = document.querySelectorAll('article, [role="article"]');
    var at = '';
    for (var i = 0; i < arts.length; i++) {
      var t = (arts[i].innerText || '').trim();
      if (t.length > at.length) at = t;
    }
    out.articleText = at.slice(0, 4000);
    out.bodyText = (document.body && document.body.innerText ? document.body.innerText : '').slice(0, 6000);
    var list = document.querySelectorAll('img');
    var imgs = [];
    var best = '';
    var bestA = 0;
    for (var j = 0; j < list.length && j < 60; j++) {
      var im = list[j];
      var src = im.currentSrc || im.src || '';
      if (!src || src.indexOf('http') !== 0) continue;
      var w = im.naturalWidth || im.width || 0;
      var h = im.naturalHeight || im.height || 0;
      if (imgs.length < 16) imgs.push(src);
      if (w >= 200 && h >= 200 && w * h > bestA && src.indexOf('/rsrc') < 0) {
        bestA = w * h;
        best = src;
      }
    }
    out.imageUrls = imgs;
    out.bestImage = best;
    var vids = document.querySelectorAll('video');
    var poster = '';
    for (var k = 0; k < vids.length; k++) {
      var p = vids[k].poster || '';
      if (p.indexOf('http') === 0) { poster = p; break; }
    }
    out.videoPoster = poster;
    return JSON.stringify(out);
  } catch (e) {
    return '';
  }
})()
