package vn.edu.usth.cam_study.model;

import android.os.Parcel;
import android.os.Parcelable;

import androidx.annotation.Nullable;
import androidx.annotation.NonNull;

public class DetectionResult implements Parcelable {
    @NonNull
    private final String label;
    private final float confidence;
    @Nullable
    private final BoundingBox boundingBox;

    public DetectionResult(@NonNull String label, float confidence, @Nullable BoundingBox boundingBox) {
        this.label = label;
        this.confidence = confidence;
        this.boundingBox = boundingBox;
    }

    @NonNull
    public String getLabel() {
        return label;
    }

    public float getConfidence() {
        return confidence;
    }

    @Nullable
    public BoundingBox getBoundingBox() {
        return boundingBox;
    }

    // Parcelable
    protected DetectionResult(Parcel in) {
        this.label = in.readString();
        this.confidence = in.readFloat();
        boolean hasBox = in.readByte() != 0;
        this.boundingBox = hasBox ? BoundingBox.CREATOR.createFromParcel(in) : null;
    }

    @Override
    public void writeToParcel(@NonNull Parcel dest, int flags) {
        dest.writeString(label);
        dest.writeFloat(confidence);
        if (boundingBox != null) {
            dest.writeByte((byte) 1);
            boundingBox.writeToParcel(dest, flags);
        } else {
            dest.writeByte((byte) 0);
        }
    }

    @Override
    public int describeContents() {
        return 0;
    }

    public static final Creator<DetectionResult> CREATOR = new Creator<DetectionResult>() {
        @Override
        public DetectionResult createFromParcel(Parcel in) {
            return new DetectionResult(in);
        }

        @Override
        public DetectionResult[] newArray(int size) {
            return new DetectionResult[size];
        }
    };

    @NonNull
    @Override
    public String toString() {
        return "DetectionResult{label='" + label + "', confidence=" + confidence + ", boundingBox=" + boundingBox + "}";
    }
}
