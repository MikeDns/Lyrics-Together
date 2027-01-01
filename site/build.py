"""Écrit le site (docs/) en français et en anglais : python3 site/build.py"""
import base64, hashlib, json
from html import escape
from pathlib import Path

DOCS = Path(__file__).resolve().parent.parent / "docs"
BASE = "https://lyricstogether.mikedansou.me/"
REPO = "https://github.com/MikeDns/Lyrics-Together"
LATEST = REPO + "/releases/latest"
PORTFOLIO = "https://portfolio.mikedansou.me/"
CONTACT = PORTFOLIO + "contact/"
LICENSED = "lrclib.net"

PAGES = {"home": ("index.html", "en/index.html"), "features": ("fonctionnalites.html", "en/features.html"),
         "shots": ("captures.html", "en/screenshots.html"), "news": ("nouveautes.html", "en/whats-new.html"),
         "faq": ("faq.html", "en/faq.html"), "download": ("telecharger.html", "en/download.html"),
         "privacy": ("confidentialite.html", "en/privacy.html"), "legal": ("mentions-legales.html", "en/legal.html")}

THEME = ("document.documentElement.classList.add('js');try{var t=localStorage.getItem('lt-site-theme');"
         "if(t==='dark'||t==='light')document.documentElement.setAttribute('data-theme',t)}catch(e){}")
CSP = ("default-src 'self'; script-src 'self' 'sha256-" + base64.b64encode(hashlib.sha256(THEME.encode()).digest()).decode() +
       "'; style-src 'self'; img-src 'self' data:; connect-src https://api.github.com; object-src 'none'; base-uri 'self'; form-action 'self'; upgrade-insecure-requests")

ARROW = ('<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.2" stroke-linecap="round" '
         'stroke-linejoin="round" aria-hidden="true"><path d="M12 3v12M7 10l5 5 5-5M5 21h14"/></svg>')


def L(lang, fr, en):
    return fr if lang == "fr" else en


def href(lang, key, anchor=""):
    target = PAGES[key][lang == "en"]
    target = target[3:] if lang == "en" else target
    return ("./" if target == "index.html" else target) + anchor


def url(path):
    return BASE + path.replace("index.html", "")


def pre(lang):
    return L(lang, "", "../")


def phone(lang, name, alt, eager=False):
    return (f'<figure class="phone"><img src="{pre(lang)}assets/shots/{name}.webp" alt="{escape(alt)}" width="900" height="1952" '
            f'loading="{"eager" if eager else "lazy"}" decoding="async"></figure>')


def button(lang):
    return f'<a class="btn btn-primary btn-lg" data-download href="{LATEST}">{ARROW}{L(lang, "Télécharger pour Android", "Download for Android")}</a>'


def meta_line(lang):
    return (f'<p class="meta"><span data-version>{L(lang, "Dernière version", "Latest version")}</span>. '
            f'{L(lang, "Gratuit, Android 5 ou plus récent.", "Free, Android 5 or later.")}</p>')


NAV = [("features", "Fonctionnalités", "Features"), ("shots", "Captures d'écran", "Screenshots"),
       ("news", "Nouveautés", "What's new"), ("faq", "Aide", "Help")]


def header(lang, key):
    fr_file, en_file = PAGES[key]
    if lang == "fr":
        switch = f'<span aria-current="true">Français</span><a href="{en_file}" hreflang="en" lang="en">English</a>'
    else:
        switch = f'<a href="../{"" if fr_file == "index.html" else fr_file}" hreflang="fr" lang="fr">Français</a><span aria-current="true">English</span>'
    links = "".join(f'<a href="{href(lang, k)}"{" aria-current=\"page\"" if k == key else ""}>{L(lang, a, b)}</a>' for k, a, b in NAV)
    return f'''<div class="topbar"><div class="wrap">
<span class="topbar-brand">MikeDns Labs</span>
<div class="topbar-links"><a href="{CONTACT}">{L(lang, "Contact", "Contact")}</a>
<button class="theme-toggle" type="button" aria-label="{L(lang, "Passer en thème clair ou sombre", "Switch between light and dark theme")}"><svg class="sun" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" aria-hidden="true"><circle cx="12" cy="12" r="4"/><path d="M12 2v2M12 20v2M4.9 4.9l1.4 1.4M17.7 17.7l1.4 1.4M2 12h2M20 12h2M4.9 19.1l1.4-1.4M17.7 6.3l1.4-1.4"/></svg><svg class="moon" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="M21 12.8A9 9 0 1111.2 3a7 7 0 009.8 9.8z"/></svg><span>{L(lang, "Thème", "Theme")}</span></button>
<span class="lang-switch" role="group" aria-label="{L(lang, "Langue", "Language")}">{switch}</span></div>
</div></div>
<header class="site-header"><div class="wrap">
<a class="brand" href="{href(lang, "home")}"><img src="{pre(lang)}assets/icon.svg" alt="" width="32" height="32"><span class="brand-name">Lyrics Together</span></a>
<button class="nav-toggle" type="button" aria-label="{L(lang, "Ouvrir le menu", "Open menu")}" aria-expanded="false"><svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round"><path d="M4 7h16M4 12h16M4 17h16"/></svg></button>
<nav class="site-nav" aria-label="{L(lang, "Navigation principale", "Main navigation")}">{links}<a class="btn btn-primary" href="{href(lang, "download")}">{L(lang, "Télécharger", "Download")}</a></nav>
</div></header>'''


def footer(lang):
    def col(title, items):
        return f'<div class="footer-col"><h2>{title}</h2><ul>' + "".join(f'<li><a href="{u}">{n}</a></li>' for n, u in items) + "</ul></div>"
    cols = (col(L(lang, "Produit", "Product"), [(L(lang, a, b), href(lang, k)) for k, a, b in NAV[:3]] + [(L(lang, "Télécharger", "Download"), href(lang, "download"))])
            + col(L(lang, "Aide", "Help"), [(L(lang, "Questions fréquentes", "FAQ"), href(lang, "faq")), ("Contact", CONTACT), (L(lang, "Code et versions", "Code and releases"), REPO)])
            + col(L(lang, "Informations légales", "Legal"), [(L(lang, "Confidentialité", "Privacy"), href(lang, "privacy")), (L(lang, "Mentions légales", "Legal notice"), href(lang, "legal"))]))
    about = L(lang, "Lyrics Together est un lecteur de musique gratuit pour Android, édité par MikeDns Labs. Conçu et maintenu par",
              "Lyrics Together is a free music player for Android, published by MikeDns Labs. Designed and maintained by")
    return f'''<footer class="site-footer"><div class="wrap"><div class="footer-top">
<div class="footer-about"><a class="brand" href="{href(lang, "home")}"><img src="{pre(lang)}assets/icon.svg" alt="" width="28" height="28"><span class="brand-name">Lyrics Together</span></a>
<p>{about} <a href="{PORTFOLIO}" rel="author">Mike Dansou</a>.</p></div>{cols}</div>
<div class="footer-bottom"><span>© 2026 MikeDns Labs. {L(lang, "Tous droits réservés.", "All rights reserved.")}</span></div></div></footer>'''


def page(lang, key, title, description, body):
    fr_file, en_file = PAGES[key]
    me = PAGES[key][lang == "en"]
    ld = ""
    if key == "home":
        ld = '<script type="application/ld+json">' + json.dumps({
            "@context": "https://schema.org", "@type": "SoftwareApplication", "name": "Lyrics Together", "description": description,
            "operatingSystem": "Android 5+", "applicationCategory": "MultimediaApplication", "url": url(me), "downloadUrl": LATEST,
            "offers": {"@type": "Offer", "price": "0", "priceCurrency": "EUR"},
            "author": {"@type": "Person", "name": "Mike Dansou", "url": PORTFOLIO}}, ensure_ascii=False) + "</script>\n"
    return f'''<!doctype html>
<html lang="{lang}">
<head>
<meta charset="utf-8">
<meta name="viewport" content="width=device-width, initial-scale=1">
<title>{escape(title)}</title>
<meta name="description" content="{escape(description)}">
<link rel="canonical" href="{url(me)}">
<link rel="alternate" hreflang="fr" href="{url(fr_file)}">
<link rel="alternate" hreflang="en" href="{url(en_file)}">
<meta name="author" content="Mike Dansou">
<meta name="theme-color" content="#ffffff" media="(prefers-color-scheme: light)">
<meta name="theme-color" content="#0b0d24" media="(prefers-color-scheme: dark)">
<link rel="icon" href="{pre(lang)}assets/icon.svg" type="image/svg+xml">
<link rel="apple-touch-icon" href="{pre(lang)}assets/icon.png">
<meta property="og:type" content="website">
<meta property="og:site_name" content="Lyrics Together">
<meta property="og:title" content="{escape(title)}">
<meta property="og:description" content="{escape(description)}">
<meta property="og:url" content="{url(me)}">
<meta property="og:image" content="{BASE}assets/social-preview.png">
<meta name="twitter:card" content="summary_large_image">
<script>{THEME}</script>
<meta http-equiv="Content-Security-Policy" content="{CSP}">
<meta name="referrer" content="strict-origin-when-cross-origin">
<link rel="stylesheet" href="{pre(lang)}assets/site.css">
<script src="{pre(lang)}assets/site.js" defer></script>
{ld}</head>
<body>
<a class="skip" href="#contenu">{L(lang, "Aller au contenu", "Skip to content")}</a>
{header(lang, key)}
<main id="contenu">
{body}
</main>
{footer(lang)}
</body>
</html>
'''


def head(title, lead):
    return f'<section class="page-head"><div class="wrap"><h1>{title}</h1><p class="lead">{lead}</p></div></section>'


def closing(lang):
    return f'''<section class="cta-band"><div class="wrap closing-inner"><div><h2>{L(lang, "Installez-le sur votre téléphone", "Put it on your phone")}</h2>
<p>{L(lang, "Un fichier de 13 Mo, sans compte ni publicité.", "A 13 MB file, no account, no ads.")}</p></div>
<div class="closing-cta">{button(lang)}</div></div></section>'''


def home(lang):
    facts = [('<path d="M4 6h16M4 12h10M4 18h13"/>', ("Ligne par ligne", "Line by line"), ("Les paroles suivent le chant.", "Lyrics follow the voice.")),
             ('<rect x="5" y="10" width="14" height="11" rx="2"/><path d="M8 10V7a4 4 0 018 0v3"/>', ("Écran verrouillé", "Lock screen"), ("La ligne chantée s'y affiche.", "Shows the line being sung.")),
             ('<path d="M20 12v9H4v-9M2 7h20v5H2zM12 21V7"/>', ("Gratuit", "Free"), ("Sans compte ni publicité.", "No account, no ads.")),
             ('<path d="M12 2l8 3v6c0 5-3.5 9-8 11-4.5-2-8-6-8-11V5z"/>', ("Votre musique reste chez vous", "Your music stays home"), ("L'audio ne quitte pas le téléphone.", "Audio never leaves the phone."))]
    facts = "".join(f'<li><svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true">{p}</svg>'
                    f'<div><strong>{L(lang, *a)}</strong><span>{L(lang, *b)}</span></div></li>' for p, a, b in facts)
    body = f'''<section class="hero"><div class="wrap hero-grid"><div>
<p class="hero-kicker">{L(lang, "Lecteur de musique pour Android", "Music player for Android")}</p>
<h1>{L(lang, "Vos morceaux, leurs paroles, ligne après ligne", "Your songs, their lyrics, line by line")}</h1>
<p class="lead">{L(lang, "Lyrics Together lit la musique de votre téléphone, retrouve les paroles synchronisées et les fait défiler au rythme du chant.",
                  "Lyrics Together plays the music on your phone, finds synced lyrics and scrolls them in time with the voice.")}</p>
<div class="cta">{button(lang)}<a class="btn btn-outline-light btn-lg" href="{href(lang, "features")}">{L(lang, "Voir les fonctionnalités", "See the features")}</a></div>{meta_line(lang)}</div>
<div class="phones">{phone(lang, "paroles", L(lang, "Paroles synchronisées en plein écran", "Full-screen synced lyrics"), True)}{phone(lang, "lecteur", L(lang, "Le lecteur avec la ligne chantée", "The player with the current line"), True)}</div></div></section>
<div class="wrap"><ul class="facts">{facts}</ul></div>
{features_block(lang)}
<section class="section section-alt"><div class="wrap"><div class="section-head"><h2>{L(lang, "Sur tablette, la liste et les paroles côte à côte", "On tablets, list and lyrics side by side")}</h2></div>
<figure class="tablet"><img src="{pre(lang)}assets/shots/tablette.webp" alt="{L(lang, "La liste des morceaux à gauche, les paroles à droite", "Song list on the left, lyrics on the right")}" width="1600" height="1000" loading="lazy"></figure></div></section>
{closing(lang)}'''
    return page(lang, "home", L(lang, "Lyrics Together – Lecteur de musique avec paroles synchronisées", "Lyrics Together – Music player with synced lyrics"),
                L(lang, "Lecteur de musique Android gratuit qui retrouve les paroles synchronisées de vos morceaux et les affiche ligne après ligne, jusque sur l'écran verrouillé.",
                  "Free Android music player that finds synced lyrics for your songs and shows them line by line, even on the lock screen."), body)


FEATURES = [
    ("paroles", ("Paroles synchronisées", "Synced lyrics"), ("Retrouvées toutes seules", "Found automatically"),
     ("À partir du titre et de l'artiste, l'appli cherche les paroles calées dans la base ouverte LRCLIB, même quand le nom du fichier vient d'un téléchargement et traîne des mots en trop.",
      "From the title and artist, the app looks up timed lyrics in the open LRCLIB database, even when the file name comes from a download and carries extra words."),
     [("Décalage réglable en touchant la ligne entendue", "Fix the timing by tapping the line you hear"), ("Calage à la main, ligne par ligne", "Manual line-by-line timing"), ("Texte collé ou autre version au choix", "Paste your own text or pick another version")]),
    ("lecteur", ("Lecteur", "Player"), ("La pochette donne sa couleur", "The cover sets the colour"),
     ("Le lecteur et la liste prennent la teinte du morceau en cours. Tirez-le vers le bas pour le ranger, glissez la pochette pour changer de morceau.",
      "Player and list take on the colour of the current song. Pull down to close, swipe the cover to skip."),
     [("Commandes et ligne chantée sur l'écran verrouillé", "Controls and current line on the lock screen"), ("Vitesse, minuterie de veille, égaliseur", "Speed, sleep timer, equaliser"), ("File d'attente à réordonner", "Reorderable queue")]),
    ("bibliotheque", ("Bibliothèque", "Library"), ("Toute votre musique, rangée", "All your music, sorted"),
     ("Morceaux, albums, artistes, dossiers et playlists. Les albums manquants sont retrouvés avec les paroles, et les morceaux à plusieurs sont reliés à chaque artiste.",
      "Songs, albums, artists, folders and playlists. Missing albums are found along with lyrics, and collaborations link to every artist."),
     [("Favoris, ajouts récents, les plus écoutés", "Favourites, recently added, most played"), ("Recherche, tris et filtres", "Search, sorting and filters")]),
    ("reglages", ("Réglages", "Settings"), ("À votre goût", "Your way"),
     ("Clair, sombre ou noir complet, plusieurs couleurs, trois tailles de paroles. Les fichiers .lrc peuvent être partagés avec les lecteurs qui les lisent.",
      "Light, dark or pure black, several colours, three lyric sizes. .lrc files can be shared with players that read them."),
     [("Nouvelles versions proposées dans l'appli", "New versions offered inside the app"), ("Bouton pour signaler un problème", "Report-a-problem button")]),
]


def features_block(lang):
    out = []
    for shot, kicker, title, text, ticks in FEATURES:
        items = "".join(f"<li>{L(lang, *t)}</li>" for t in ticks)
        out.append(f'<div class="feature"><div class="feature-text"><p class="kicker">{L(lang, *kicker)}</p><h2>{L(lang, *title)}</h2><p>{L(lang, *text)}</p>'
                   f'<ul class="ticks">{items}</ul></div><div class="feature-art">{phone(lang, shot, L(lang, *title))}</div></div>')
    return f'<section class="section"><div class="wrap">{"".join(out)}</div></section>'


def features(lang):
    return page(lang, "features", L(lang, "Fonctionnalités – Lyrics Together", "Features – Lyrics Together"),
                L(lang, "Paroles synchronisées, lecteur, bibliothèque et réglages de Lyrics Together.", "Synced lyrics, player, library and settings in Lyrics Together."),
                head(L(lang, "Fonctionnalités", "Features"), L(lang, "Ce que fait l'appli, écran par écran.", "What the app does, screen by screen.")) + features_block(lang) + closing(lang))


def shots(lang):
    items = [("bibliotheque", ("Morceaux", "Songs"), ("La liste, avec le morceau en cours.", "The list, with the current song.")),
             ("lecteur", ("Lecteur", "Player"), ("La pochette et la ligne chantée.", "Cover and current line.")),
             ("paroles", ("Paroles", "Lyrics"), ("Touchez une ligne pour y aller.", "Tap a line to jump there.")),
             ("reglages", ("Réglages", "Settings"), ("Les thèmes se voient avant d'être choisis.", "Preview themes before picking one.")),
             ("themes", ("Thème Forêt", "Forest theme"), ("L'une des couleurs fixes, en sombre.", "One of the fixed colours, in dark mode."))]
    grid = "".join(f'<div>{phone(lang, s, L(lang, *t))}<h2>{L(lang, *t)}</h2><p>{L(lang, *d)}</p></div>' for s, t, d in items)
    return page(lang, "shots", L(lang, "Captures d'écran – Lyrics Together", "Screenshots – Lyrics Together"),
                L(lang, "Lyrics Together en images.", "Lyrics Together in pictures."),
                head(L(lang, "Captures d'écran", "Screenshots"), L(lang, "Les titres et les paroles montrés ici sont inventés.", "The titles and lyrics shown here are made up."))
                + f'<section class="section-tight"><div class="wrap"><div class="gallery">{grid}</div></div></section>')


NEWS = [("0.6.1", ("1er janvier 2027", "1 January 2027"), [
            ("L'appli peut écouter un morceau pour en retrouver les paroles, même si le nom du fichier est faux.", "The app can listen to a song to find its lyrics, even when the file name is wrong."),
            ("Un fichier qui enchaîne plusieurs chants reçoit les paroles de chacun.", "A file that strings several songs together gets the lyrics of each one."),
            ("Les paroles se calent sur la voix, y compris un texte collé.", "Lyrics are timed to the voice, pasted text included."),
            ("Les versions d'essai peuvent être proposées dans l'appli, à qui le demande.", "Trial versions can be offered in the app, if you ask for them.")]),
        ("0.5.0", ("31 décembre 2026", "31 December 2026"), [
            ("Les réglages ont leur propre page, avec un aperçu des thèmes.", "Settings have their own page, with theme previews."),
            ("Les nouvelles versions sont proposées à l'ouverture.", "New versions are offered when you open the app."),
            ("Partage des paroles avec les lecteurs qui lisent les fichiers .lrc.", "Lyrics sharing with players that read .lrc files."),
            ("Un bouton pour signaler un problème.", "A button to report a problem.")]),
        ("0.4.0", ("31 décembre 2026", "31 December 2026"), [
            ("La couleur de la pochette, des thèmes au choix et un noir complet.", "Cover-based colour, selectable themes and pure black."),
            ("Des animations qui suivent vos gestes.", "Animations that follow your gestures.")]),
        ("0.3.0", ("31 décembre 2026", "31 December 2026"), [
            ("Première version publique : bibliothèque, lecteur, paroles synchronisées, écran verrouillé.", "First public version: library, player, synced lyrics, lock screen.")])]


def news(lang):
    body = "".join(f'<h2>Version {v}</h2><p>{L(lang, *d)}</p><ul>' + "".join(f"<li>{L(lang, *i)}</li>" for i in items) + "</ul>" for v, d, items in NEWS)
    return page(lang, "news", L(lang, "Nouveautés – Lyrics Together", "What's new – Lyrics Together"),
                L(lang, "Ce que chaque version de Lyrics Together apporte.", "What each Lyrics Together version brings."),
                head(L(lang, "Nouveautés", "What's new"), L(lang, "Version par version.", "Version by version.")) + f'<section class="section-tight"><div class="wrap narrow prose">{body}</div></section>')


FAQ = [
    (("Comment l'installer ?", "How do I install it?"),
     ("Téléchargez le fichier .apk depuis votre téléphone et ouvrez-le. La première fois, Android demande d'autoriser le navigateur à installer des applis : acceptez, puis revenez à l'installation.",
      "Download the .apk file on your phone and open it. The first time, Android asks you to let the browser install apps: allow it, then go back to the installation.")),
    (("Existe-t-il une version iPhone ?", "Is there an iPhone version?"), ("Non, Lyrics Together est une appli Android.", "No, Lyrics Together is an Android app.")),
    (("Les paroles d'un morceau sont introuvables.", "No lyrics for a song."),
     ("Touchez « Écouter le morceau » : le téléphone transcrit le chant, retrouve la chanson et cale les paroles. Il faut télécharger un modèle une fois, sur un téléphone 64 bits. Vous pouvez aussi chercher avec un autre titre ou coller le texte.",
      "Tap “Écouter le morceau” (listen to the song): the phone transcribes the singing, finds the song and times its lyrics. It needs a one-time model download and a 64-bit phone. You can also search with another title or paste the text.")),
    (("Les paroles arrivent trop tôt ou trop tard.", "Lyrics come too early or too late."),
     ("Options des paroles, « Décaler toutes les paroles », puis touchez la ligne que vous entendez.", "In the lyrics options, choose to shift all lyrics, then tap the line you hear.")),
    (("Ma musique est-elle envoyée quelque part ?", "Is my music sent anywhere?"),
     ("Non. Seuls le titre et l'artiste partent vers lrclib.net pour chercher les paroles, avec quelques mots du refrain si vous faites écouter un morceau. La recherche automatique peut être coupée.",
      "No. Only title and artist go to lrclib.net to look up lyrics, plus a few words of the chorus if you have a song listened to. Automatic search can be turned off.")),
    (("Comment se font les mises à jour ?", "How do updates work?"),
     ("L'appli les vérifie à l'ouverture et vous les propose. Vous pouvez aussi toucher « Chercher une mise à jour » dans les réglages.",
      "The app checks when you open it and offers them. You can also check from the settings.")),
    (("Comment signaler un problème ?", "How do I report a problem?"),
     (f"Depuis les réglages, « Signaler un problème », ou par la <a href=\"{CONTACT}\">page Contact</a>.", f"From the settings, use the report button, or the <a href=\"{CONTACT}\">contact page</a>.")),
]


def faq(lang):
    body = "".join(f"<details><summary>{L(lang, *q)}</summary><p>{L(lang, *a)}</p></details>" for q, a in FAQ)
    return page(lang, "faq", L(lang, "Aide – Lyrics Together", "Help – Lyrics Together"),
                L(lang, "Installation, paroles, mises à jour : les réponses.", "Installation, lyrics, updates: the answers."),
                head(L(lang, "Questions fréquentes", "Frequently asked questions"), L(lang, "Installation, paroles et mises à jour.", "Installation, lyrics and updates."))
                + f'<section class="section-tight"><div class="wrap narrow faq">{body}</div></section>')


def download(lang):
    body = f'''<section class="page-head download-head"><div class="wrap narrow"><img class="app-icon" src="{pre(lang)}assets/icon.svg" alt="" width="96" height="96">
<h1>{L(lang, "Télécharger Lyrics Together", "Download Lyrics Together")}</h1><p class="lead">{L(lang, "Ouvrez cette page sur votre téléphone, puis installez le fichier.", "Open this page on your phone, then install the file.")}</p>
<div class="cta">{button(lang)}</div>{meta_line(lang)}</div></section>
<section class="section-tight"><div class="wrap narrow prose">
<h2>{L(lang, "En trois gestes", "Three steps")}</h2><ol><li>{L(lang, "Touchez « Télécharger ».", "Tap Download.")}</li><li>{L(lang, "Ouvrez le fichier et autorisez l'installation si Android le demande.", "Open the file and allow the installation if Android asks.")}</li><li>{L(lang, "Ouvrez l'appli et autorisez l'accès à la musique.", "Open the app and allow access to your music.")}</li></ol>
<h2 id="configuration">{L(lang, "Il vous faut", "Requirements")}</h2><ul><li>{L(lang, "Android 5 ou plus récent", "Android 5 or later")}</li><li>{L(lang, "Des fichiers audio sur le téléphone ou la carte mémoire", "Audio files on the phone or memory card")}</li><li>{L(lang, "Internet seulement pour chercher des paroles et les mises à jour", "Internet only to search for lyrics and updates")}</li></ul>
<p>{L(lang, "Toutes les versions et leurs empreintes sont sur", "Every version and its checksum is on")} <a href="{REPO}/releases">GitHub</a>.</p></div></section>'''
    return page(lang, "download", L(lang, "Télécharger – Lyrics Together", "Download – Lyrics Together"),
                L(lang, "Télécharger Lyrics Together, gratuit pour Android.", "Download Lyrics Together, free for Android."), body)


def prose(lang, key, title, lead, description, sections):
    body = "".join(f"<h2>{L(lang, *h)}</h2>{L(lang, *t)}" for h, t in sections)
    return page(lang, key, f"{title} – Lyrics Together", description, head(title, lead) + f'<section class="section-tight"><div class="wrap narrow prose">{body}</div></section>')


def privacy(lang):
    return prose(lang, "privacy", L(lang, "Confidentialité", "Privacy"), L(lang, "Ce que l'appli et ce site font de vos données. Mise à jour : 1er janvier 2027.", "What the app and this site do with your data. Updated 1 January 2027."),
                 L(lang, "Politique de confidentialité de Lyrics Together.", "Lyrics Together privacy policy."), [
        (("L'appli", "The app"), ("<p>Pas de compte, pas de publicité, pas de mesure d'audience. Vos listes, réglages et paroles restent sur le téléphone, et l'audio n'en sort jamais.</p><p>Elle se connecte à lrclib.net avec le titre et l'artiste pour chercher paroles et albums, et à GitHub pour les nouvelles versions et leurs règles. Si vous faites écouter un morceau, la transcription se fait sur le téléphone ; seuls quelques mots qui reviennent dans le chant sont envoyés à lrclib.net, et le modèle est téléchargé depuis huggingface.co. La recherche automatique et la proposition des mises à jour se coupent dans les réglages.</p><p>Un signalement de problème ne part que si vous l'envoyez : vous le relisez, puis choisissez par où.</p>",
                                  "<p>No account, no ads, no analytics. Your playlists, settings and lyrics stay on the phone, and audio never leaves it.</p><p>It connects to lrclib.net with title and artist to find lyrics and albums, and to GitHub for new versions and their rules. If you have a song listened to, it is transcribed on the phone; only a few recurring words of the singing are sent to lrclib.net, and the model is downloaded from huggingface.co. Automatic search and update prompts can be turned off in the settings.</p><p>A problem report only leaves if you send it: you read it, then choose how.</p>")),
        (("Ce site", "This site"), ("<p>Il est hébergé par GitHub Pages ; GitHub reçoit l'adresse IP des visiteurs pour livrer les pages. Votre navigateur interroge l'API publique de GitHub pour connaître la dernière version. Aucun cookie ; seul le choix du thème est gardé dans votre navigateur.</p>",
                                    "<p>It is hosted on GitHub Pages; GitHub receives visitors' IP addresses to serve pages. Your browser queries GitHub's public API to get the latest version. No cookies; only your theme choice is kept in your browser.</p>")),
        (("Vos droits", "Your rights"), (f"<p>Pour toute question, écrivez par la <a href=\"{CONTACT}\">page Contact</a>. Vous pouvez aussi saisir la CNIL.</p>",
                                         f"<p>For any question, use the <a href=\"{CONTACT}\">contact page</a>. You may also contact the French data protection authority (CNIL).</p>"))])


def legal(lang):
    return prose(lang, "legal", L(lang, "Mentions légales", "Legal notice"), L(lang, "Qui édite Lyrics Together et ce site.", "Who publishes Lyrics Together and this site."),
                 L(lang, "Mentions légales de Lyrics Together.", "Lyrics Together legal notice."), [
        (("Éditeur", "Publisher"), (f"<p>MikeDns Labs, nom sous lequel Mike DANSOU publie ses logiciels, à titre personnel et non commercial. Directeur de la publication : Mike DANSOU. Contact : <a href=\"{CONTACT}\">page Contact</a>.</p>",
                                    f"<p>MikeDns Labs, the name under which Mike DANSOU publishes software, personally and non-commercially. Publication director: Mike DANSOU. Contact: <a href=\"{CONTACT}\">contact page</a>.</p>")),
        (("Hébergement", "Hosting"), ("<p>GitHub, Inc., 88 Colin P. Kelly Jr. Street, San Francisco, CA 94107, États-Unis.</p>", "<p>GitHub, Inc., 88 Colin P. Kelly Jr. Street, San Francisco, CA 94107, USA.</p>")),
        (("Paroles et musique", "Lyrics and music"), ("<p>L'appli ne fournit aucune musique. Les paroles viennent de la base communautaire LRCLIB et restent la propriété de leurs auteurs. Les titres et paroles montrés sur ce site sont inventés.</p>",
                                                      "<p>The app provides no music. Lyrics come from the community database LRCLIB and remain their authors' property. Titles and lyrics shown on this site are made up.</p>"))])


BUILD = {"home": home, "features": features, "shots": shots, "news": news, "faq": faq, "download": download, "privacy": privacy, "legal": legal}

for key, make in BUILD.items():
    for lang, path in zip(("fr", "en"), PAGES[key]):
        (DOCS / path).write_text(make(lang), encoding="utf-8")
(DOCS / "CNAME").write_text("lyricstogether.mikedansou.me\n")
(DOCS / ".nojekyll").write_text("")
(DOCS / "robots.txt").write_text(f"User-agent: *\nAllow: /\n\nSitemap: {BASE}sitemap.xml\n")
(DOCS / "sitemap.xml").write_text('<?xml version="1.0" encoding="UTF-8"?>\n<urlset xmlns="http://www.sitemaps.org/schemas/sitemap/0.9">\n'
                                  + "".join(f"<url><loc>{url(p)}</loc></url>\n" for pair in PAGES.values() for p in pair) + "</urlset>\n")
