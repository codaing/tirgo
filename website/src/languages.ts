/** What the app itself translated and said: every sentence and recording here is its own output. */
export const languages = {
  en: { en: 'English', he: 'אנגלית', they: 'The train station is ten minutes from here. Just go straight.', reply: 'Thank you! Is it open now?' },
  he: { en: 'Hebrew', he: 'עברית', they: 'תחנת הרכבת נמצאת במרחק עשר דקות מכאן. פשוט לכו ישר.', reply: 'תודה! האם זה פתוח עכשיו?' },
  es: { en: 'Spanish', he: 'ספרדית', they: 'La estación de tren está a diez minutos de aquí. Solo ve directamente.', reply: '¡Gracias! ¿Está abierto ahora?' },
  it: { en: 'Italian', he: 'איטלקית', they: 'La stazione dei treni è a dieci minuti da qui. Passa dritto.', reply: 'Grazie! È aperto ora?' },
  de: { en: 'German', he: 'גרמנית', they: 'Der Bahnhof ist zehn Minuten von hier entfernt. Fahr einfach geradeaus.', reply: 'Danke! Ist es jetzt geöffnet?' },
  ru: { en: 'Russian', he: 'רוסית', they: 'Железнодорожная станция находится в десяти минутах отсюда. Просто иди прямо.', reply: 'Спасибо! Сейчас открыто?' },
} as const

export type Lang = keyof typeof languages
export const codes = Object.keys(languages) as Lang[]
export const direction = (l: string) => (l === 'he' || l === 'ar' ? 'rtl' : 'ltr')

/** The other languages the app speaks, each with its own translation of "Thank you! Is it open now?" */
const spoken: Record<string, string> = {
  ar: "شكرًا! هل هو مفتوح الآن؟",
  bg: "Благодаря! Отворено ли е сега?",
  cs: "Díky! Je to teď otevřené?",
  da: "Tak! Er det åben nu?",
  el: "Ευχαριστώ! Είναι ανοιχτό τώρα;",
  et: "Aitäh! Kas see on praegu avatud?",
  fi: "Kiitos! Onko se nyt auki?",
  fr: "Merci ! Est-ce que c'est ouvert maintenant ?",
  hi: "धन्यवाद! क्या यह अभी खुला है?",
  hr: "Hvala! Je li ovo sada otvoreno?",
  hu: "Köszönöm! Ez most nyitott?",
  id: "Terima kasih! Apakah ini sudah terbuka sekarang?",
  ja: "ありがとうございます!今開いてますか?",
  ko: "감사합니다! 지금 열려 있나요?",
  lt: "Ačiū! Ar tai dabar atidaryta?",
  lv: "Paldies! Vai tas tagad ir atvērts?",
  nl: "Dank je! Is het nu open?",
  pl: "Dziękuję! Czy jest to teraz otwarte?",
  pt: "Obrigado! Está aberto agora?",
  ro: "Mulțumesc! Este deschis acum?",
  sk: "Ďakujem! Je to teraz otvorené?",
  sl: "Hvala! Je zdaj odprto?",
  sv: "Tack! Är det öppen nu?",
  tr: "Teşekkürler! Şimdi açık mı?",
  uk: "Дякую! Чи це зараз відкрите?",
  vi: "Cảm ơn! Bây giờ nó có mở không?",
}
/** Understood and translated, but shown on the screen only. */
const silent = 'am be sr bs mk bn km fa gu pa si or as mr ur ms ka hy kk ky ku mn my no is af sq ta te kn ml tg th lo tk az tt ba uz yue zh'.split(' ')
/** Languages without a flag of their own are known by a letter of their script. */
export const letters: Record<string, string> = { as: 'ৰ', gu: 'ગ', or: 'ଓ', ta: 'த', te: 'తె', kn: 'ಕ', ml: 'മ', mr: 'म', pa: 'ਪ' }

export const replies: Record<string, string> = { ...Object.fromEntries(codes.map((c) => [c, languages[c].reply])), ...spoken }
export const all = [...Object.keys(replies), ...silent]
