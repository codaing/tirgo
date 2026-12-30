/** What the app itself translated and said: every sentence and recording here is its own output. */
export const languages = {
  en: { en: 'English', he: 'אנגלית', mb: 0, they: 'The train station is ten minutes from here. Just go straight.', reply: 'Thank you! Is it open now?' },
  he: { en: 'Hebrew', he: 'עברית', mb: 0, they: 'תחנת הרכבת נמצאת במרחק עשר דקות מכאן. פשוט לכו ישר.', reply: 'תודה! האם זה פתוח עכשיו?' },
  es: { en: 'Spanish', he: 'ספרדית', mb: 17, they: 'La estación de tren está a diez minutos de aquí. Solo ve directamente.', reply: '¡Gracias! ¿Está abierto ahora?' },
  it: { en: 'Italian', he: 'איטלקית', mb: 18, they: 'La stazione dei treni è a dieci minuti da qui. Passa dritto.', reply: 'Grazie! È aperto ora?' },
  de: { en: 'German', he: 'גרמנית', mb: 67, they: 'Der Bahnhof ist zehn Minuten von hier entfernt. Fahr einfach geradeaus.', reply: 'Danke! Ist es jetzt geöffnet?' },
  ru: { en: 'Russian', he: 'רוסית', mb: 59, they: 'Железнодорожная станция находится в десяти минутах отсюда. Просто иди прямо.', reply: 'Спасибо! Сейчас открыто?' },
} as const

export type Lang = keyof typeof languages
export const codes = Object.keys(languages) as Lang[]
export const direction = (l: Lang) => (l === 'he' ? 'rtl' : 'ltr')
