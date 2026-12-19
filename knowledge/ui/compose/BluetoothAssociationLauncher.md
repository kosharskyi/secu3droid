## A canceled companion chooser must not restart discovery

Only the explicit discovery timeout result on API 34 and later offers a retry on Start. A cancellation or user rejection can also return no device. Forward the null selection to clear pending state without starting another search or switching to manual pairing.
