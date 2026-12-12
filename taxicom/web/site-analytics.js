(() => {
  const { measurementId, host } = document.currentScript.dataset;
  const hostname = window.location.hostname.replace(/^www\./, '');
  if (!/^G-[A-Z0-9]+$/.test(measurementId ?? '') || hostname !== host) return;
  if (!/^\/(?:[a-z]{2}(?:-[a-z]{2})?\/?)?$/i.test(window.location.pathname)) return;

  const button = document.querySelector('[data-analytics-preference]');
  if (!button || navigator.globalPrivacyControl === true || navigator.doNotTrack === '1') return;

  const storageKey = 'site-analytics-consent';
  const disableKey = `ga-disable-${measurementId}`;
  const labels = {
    en: 'Allow Google Analytics',
    es: 'Permitir Google Analytics',
    pl: 'Zezwól na Google Analytics',
    ru: 'Разрешить Google Analytics',
  };

  let allowed = false;
  let sentPageView = false;
  try {
    allowed = window.localStorage.getItem(storageKey) === 'granted';
  } catch {
    // Keep analytics off when no preference can be read.
  }

  function updateButton() {
    const language = document.documentElement.lang.toLowerCase().split('-')[0];
    button.textContent = labels[language] ?? labels.en;
    button.setAttribute('aria-pressed', String(allowed));
  }

  function setAnalytics() {
    window[disableKey] = !allowed;
    if (!allowed || sentPageView) return;
    sentPageView = true;

    window.dataLayer ??= [];
    function gtag() {
      window.dataLayer.push(arguments);
    }

    gtag('consent', 'default', {
      analytics_storage: 'granted',
      ad_storage: 'denied',
      ad_user_data: 'denied',
      ad_personalization: 'denied',
    });
    gtag('js', new Date());
    const publicPage = `${window.location.origin}${window.location.pathname}`;
    gtag('config', measurementId, {
      send_page_view: false,
      allow_google_signals: false,
      allow_ad_personalization_signals: false,
      page_location: publicPage,
      page_referrer: '',
    });
    gtag('event', 'page_view', { page_location: publicPage, page_referrer: '' });

    const tag = document.createElement('script');
    tag.async = true;
    tag.setAttribute('fetchpriority', 'low');
    tag.referrerPolicy = 'no-referrer';
    tag.src = `https://www.googletagmanager.com/gtag/js?id=${measurementId}`;
    document.head.append(tag);
  }

  button.addEventListener('click', () => {
    allowed = !allowed;
    try {
      window.localStorage.setItem(storageKey, allowed ? 'granted' : 'denied');
    } catch {
      // The preference remains valid for this page when storage is unavailable.
    }
    updateButton();
    setAnalytics();
  });

  new MutationObserver(updateButton).observe(document.documentElement, {
    attributes: true,
    attributeFilter: ['lang'],
  });
  updateButton();
  button.hidden = false;
  setAnalytics();
})();
