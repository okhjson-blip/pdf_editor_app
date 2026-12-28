(() => {
  const API_LATEST_URL = 'https://api.github.com/repos/okhjson-blip/pdf_editor_app/releases/latest';
  const FALLBACK_APK_URL =
    'https://github.com/okhjson-blip/pdf_editor_app/releases/latest/download/SimplePdfEditor-latest.apk';
  const PAGE_URL = 'https://okhjson-blip.github.io/pdf_editor_app/';

  const downloadBtn = document.getElementById('download-apk-btn');
  const downloadLabel = document.getElementById('download-btn-label');
  const copyLinkBtn = document.getElementById('copy-link-btn');
  const versionMeta = document.getElementById('meta-version');
  const sizeMeta = document.getElementById('meta-size');
  const dateMeta = document.getElementById('meta-date');
  const releaseNotesLink = document.getElementById('release-notes-link');
  const apkShaEl = document.getElementById('apk-sha256');
  const deviceNotice = document.getElementById('device-notice');
  const deviceNoticeText = document.getElementById('device-notice-text');
  const toastEl = document.getElementById('toast');

  let toastTimer = null;

  function showToast(message) {
    if (!toastEl) return;
    toastEl.textContent = message;
    toastEl.classList.add('is-visible');
    if (toastTimer) clearTimeout(toastTimer);
    toastTimer = setTimeout(() => {
      toastEl.classList.remove('is-visible');
    }, 2400);
  }

  function formatBytesToMb(bytes) {
    if (!bytes || typeof bytes !== 'number') return null;
    return `${(bytes / (1024 * 1024)).toFixed(1)} MB`;
  }

  function formatKoreanDate(isoString) {
    if (!isoString) return null;
    const d = new Date(isoString);
    if (Number.isNaN(d.getTime())) return null;
    const yyyy = d.getFullYear();
    const mm = String(d.getMonth() + 1).padStart(2, '0');
    const dd = String(d.getDate()).padStart(2, '0');
    return `${yyyy}.${mm}.${dd}`;
  }

  function updateDeviceGuidance() {
    if (!deviceNotice || !deviceNoticeText) return;
    const ua = navigator.userAgent || '';
    const isAndroid = /Android/i.test(ua);
    const isIos = /iPhone|iPad|iPod/i.test(ua);

    if (isAndroid) {
      deviceNotice.classList.add('is-android');
      deviceNoticeText.textContent =
        '안드로이드 기기에서 접속하셨습니다. 아래 버튼을 눌러 APK를 받은 뒤 바로 설치하세요.';
    } else if (isIos) {
      deviceNotice.classList.add('is-ios');
      deviceNoticeText.textContent =
        '이 앱은 안드로이드 휴대폰(Android 8.0 이상) 전용 APK입니다. 안드로이드 기기에서 링크를 열어 설치해 주세요.';
    } else {
      deviceNoticeText.textContent =
        'PC에서 보고 계신다면 오른쪽 QR 코드를 휴대폰 카메라로 스캔하면 바로 다운로드 페이지가 열립니다.';
    }
  }

  async function hydrateLatestRelease() {
    if (downloadBtn) {
      downloadBtn.href = FALLBACK_APK_URL;
    }
    try {
      const response = await fetch(API_LATEST_URL, {
        headers: { Accept: 'application/vnd.github+json' }
      });
      if (!response.ok) return;
      const release = await response.json();

      const tag = typeof release.tag_name === 'string' ? release.tag_name : '';
      const assets = Array.isArray(release.assets) ? release.assets : [];
      const latestAsset = assets.find((a) => a.name === 'SimplePdfEditor-latest.apk');
      const versionedAsset = assets.find(
        (a) => typeof a.name === 'string' && a.name.endsWith('.apk') && a.name !== 'SimplePdfEditor-latest.apk'
      );
      const chosenAsset = latestAsset || versionedAsset;

      if (chosenAsset && chosenAsset.browser_download_url && downloadBtn) {
        downloadBtn.href = chosenAsset.browser_download_url;
      }

      if (tag && versionMeta) {
        versionMeta.textContent = `최신 ${tag}`;
      }
      if (tag && downloadLabel) {
        downloadLabel.textContent = `APK 바로 다운로드 (${tag})`;
      }

      const mbText = chosenAsset ? formatBytesToMb(chosenAsset.size) : null;
      if (mbText && sizeMeta) {
        sizeMeta.textContent = mbText;
      }

      const dateText = formatKoreanDate(release.published_at);
      if (dateText && dateMeta) {
        dateMeta.textContent = `${dateText} 배포`;
      }

      if (release.html_url && releaseNotesLink) {
        releaseNotesLink.href = release.html_url;
      }

      if (apkShaEl) {
        const digestRaw = chosenAsset && typeof chosenAsset.digest === 'string' ? chosenAsset.digest : '';
        if (digestRaw.startsWith('sha256:')) {
          apkShaEl.textContent = digestRaw.slice('sha256:'.length);
        } else if (typeof release.body === 'string') {
          const match = release.body.match(/SHA-256:\s*`([0-9a-f]{64})`/i);
          if (match) apkShaEl.textContent = match[1];
        }
      }
    } catch (_err) {
      // Keep static fallback URL and metadata seamlessly
    }
  }

  async function copyShareLink() {
    const shareUrl = PAGE_URL;
    try {
      if (navigator.clipboard && window.isSecureContext) {
        await navigator.clipboard.writeText(shareUrl);
      } else {
        const input = document.createElement('input');
        input.value = shareUrl;
        input.setAttribute('readonly', '');
        input.style.position = 'fixed';
        input.style.opacity = '0';
        document.body.appendChild(input);
        input.select();
        document.execCommand('copy');
        document.body.removeChild(input);
      }
      showToast('다운로드 페이지 링크를 복사했습니다.');
    } catch (_err) {
      showToast('링크 복사에 실패했습니다. 주소창의 URL을 복사해 주세요.');
    }
  }

  updateDeviceGuidance();
  hydrateLatestRelease();

  if (copyLinkBtn) {
    copyLinkBtn.addEventListener('click', copyShareLink);
  }
})();
