/* eslint-disable @next/next/no-img-element */
import { day, type Design, type IdCard } from "./types";

/** One card at its real size (85.6 mm by 54 mm), for the screen and for printing. */
export function CardFace({
  card,
  design,
  school,
  qr,
}: {
  card: IdCard;
  design: Design;
  school: string;
  qr?: string;
}) {
  const portrait = design.layout === "PORTRAIT";
  const details = [
    card.group,
    card.number ? `No. ${card.number}` : null,
    design.showBirthDate && card.birthDate ? `Born ${day(card.birthDate)}` : null,
    design.showBloodGroup && card.bloodGroup ? `Blood group ${card.bloodGroup}` : null,
    design.showPhone && card.phone
      ? `${card.holderType === "STUDENT" ? "Parent" : "Phone"} ${card.phone}`
      : null,
  ].filter(Boolean);
  return (
    <article
      aria-label={`ID card of ${card.name}`}
      className="relative flex shrink-0 break-inside-avoid flex-col overflow-hidden rounded-[3mm] border border-gray-300 bg-white text-gray-900 [print-color-adjust:exact]"
      style={{
        width: portrait ? "54mm" : "85.6mm",
        height: portrait ? "85.6mm" : "54mm",
      }}
    >
      <header
        className="px-[2mm] py-[1.2mm] text-center text-white"
        style={{ background: design.accent }}
      >
        <p className="truncate text-[9pt] leading-tight font-bold">{school}</p>
        <p className="truncate text-[6.5pt] leading-tight">{design.heading}</p>
      </header>
      <div
        className={`flex min-h-0 flex-1 items-center gap-[2mm] p-[2mm] ${portrait ? "flex-col text-center" : ""}`}
      >
        {card.photoUrl ? (
          <img
            src={card.photoUrl}
            alt={`Photograph of ${card.name}`}
            className="h-[26mm] w-[21mm] rounded-[1mm] object-cover"
          />
        ) : (
          <div className="flex h-[26mm] w-[21mm] items-center justify-center rounded-[1mm] bg-gray-100 text-[6pt] text-gray-500">
            No photo
          </div>
        )}
        <div className="min-w-0 flex-1">
          <p className="text-[9pt] leading-tight font-bold break-words">{card.name}</p>
          {details.map((d) => (
            <p key={d} className="text-[6.5pt] leading-snug">
              {d}
            </p>
          ))}
        </div>
      </div>
      <footer className="flex items-end justify-between gap-[1.5mm] px-[2mm] pb-[1.5mm]">
        <div className="min-w-0 text-[5.5pt] leading-tight text-gray-700">
          <p className="font-mono font-bold">{card.serial}</p>
          {card.validUntil && <p>Valid until {day(card.validUntil)}</p>}
          {design.footer && <p>{design.footer}</p>}
          {design.signatory && (
            <p className="mt-[2.5mm] border-t border-gray-400">{design.signatory}</p>
          )}
        </div>
        {qr && <img src={qr} alt="QR code to check this card" className="size-[15mm] shrink-0" />}
      </footer>
    </article>
  );
}
