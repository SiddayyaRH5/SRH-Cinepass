export default function CinemaScreen({ screenLabel }) {
  return (
    <div
      className="premium-screen"
      role="img"
      aria-label="Curved cinema screen at the front of the auditorium"
    >
      <span className="premium-screen__halo" aria-hidden="true" />
      <span className="premium-screen__arc" aria-hidden="true" />
      <span className="premium-screen__label">
        <strong>SCREEN</strong>
        {screenLabel && <em>{screenLabel}</em>}
        <small>All eyes this way</small>
      </span>
    </div>
  );
}
