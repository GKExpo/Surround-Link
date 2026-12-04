"""Common interface for SurroundLink audio transports."""

CODEC_PCM = 0
CODEC_OPUS = 1


class AudioTransport:
    name = "base"

    def send_audio(self, seq, target_us, payload, codec_id=CODEC_PCM, flags=0):
        raise NotImplementedError

    def send_control(self, message):
        pass

    def poll_control(self):
        return None

    def close(self):
        pass
