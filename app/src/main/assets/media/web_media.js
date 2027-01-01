(function () {
	'use strict';
	if (window.__muslimMediaMediaInstalled) return;
	window.__muslimMediaMediaInstalled = true;

	function mediaTitle(media) {
		var title = document.title || '';
		var og = document.querySelector('meta[property="og:title"],meta[name="twitter:title"]');
		if (og && og.content) title = og.content;
		if (!title) title = 'تشغيل الوسائط';
		return title.slice(0, 180);
	}

	function activeMedia() {
		var list = Array.from(document.querySelectorAll('video,audio'));
		var playing = list.find(function (media) {
			return !media.paused && !media.ended;
		});
		return playing || list[0] || null;
	}

	function report() {
		var media = activeMedia();
		if (!media || typeof MuslimMediaMedia === 'undefined') return;
		MuslimMediaMedia.state(mediaTitle(media), !media.paused && !media.ended,
				Number.isFinite(media.currentTime) ? media.currentTime : 0,
				Number.isFinite(media.duration) ? media.duration : 0);
	}

	window.__muslimMediaMediaToggle = function () {
		var media = activeMedia();
		if (!media) return;
		if (media.paused) media.play(); else media.pause();
		setTimeout(report, 100);
	};

	window.__muslimMediaMediaSeek = function (seconds) {
		var media = activeMedia();
		if (!media || !Number.isFinite(media.duration)) return;
		media.currentTime = Math.max(0, Math.min(media.duration, media.currentTime + seconds));
		setTimeout(report, 100);
	};

	window.__muslimMediaMediaStop = function () {
		var list = Array.from(document.querySelectorAll('video,audio'));
		list.forEach(function (media) {
			try { media.pause(); media.currentTime = 0; } catch (error) {}
		});
		report();
	};

	function attach(media) {
		['play','pause','ended','seeked','durationchange'].forEach(function (event) {
			if (media.__muslimMediaEventAttached) return;
			media.addEventListener(event, report);
		});
		media.__muslimMediaEventAttached = true;
	}

	function scan() {
		Array.from(document.querySelectorAll('video,audio')).forEach(attach);
		report();
	}

	scan();
	if (document.readyState !== 'complete') {
		document.addEventListener('DOMContentLoaded', scan);
		window.addEventListener('load', scan);
	}
	new MutationObserver(scan).observe(document.documentElement || document,
			{ childList: true, subtree: true });
	setInterval(report, 5000);
})();
