(ns task-c6-test
  (:require [clojure.test :refer [deftest is run-tests]]
            [task-c6 :refer [book-tickets empty-map route]])
  (:import [java.util.concurrent CyclicBarrier TimeUnit]))

(defn- remaining [route-map from to]
  @(get-in route-map [:forward from to :tickets]))

(deftest prefers-price-and-reroutes-when-the-cheaper-trip-sells-out
  (let [route-map (-> empty-map
                      (route "A" "C" 100 1)
                      (route "A" "B" 30 1)
                      (route "B" "C" 20 2))]
    (is (= {:price 50 :path '("B" "C")} (book-tickets route-map "A" "C")))
    (is (= 0 (remaining route-map "A" "B")))
    (is (= {:price 100 :path '("C")} (book-tickets route-map "A" "C")))
    (is (= {:error :no-tickets} (book-tickets route-map "A" "C")))
    (is (= 1 (remaining route-map "B" "C")))))

(deftest respects-the-direction-and-handles-a-trip-to-the-same-city
  (let [route-map (route empty-map "A" "B" 100 1)]
    (is (= {:price 0 :path '()} (book-tickets route-map "A" "A")))
    (is (= {:error :no-tickets} (book-tickets route-map "B" "A")))
    (is (= 1 (remaining route-map "A" "B")))))

(deftest concurrent-customers-do-not-oversell-or-lose-partial-tickets
  (let [route-map (-> empty-map
                      (route "A" "B" 20 5)
                      (route "B" "C" 30 2))
        customers 8
        barrier (CyclicBarrier. customers)
        starts (atom 0)
        workers (vec (repeatedly customers
                                 #(future
                                    (.await barrier 10 TimeUnit/SECONDS)
                                    (book-tickets route-map "A" "C" starts))))
        results (mapv deref workers)]
    (is (= {{:price 50 :path '("B" "C")} 2
            {:error :no-tickets} 6}
           (frequencies results)))
    (is (= 3 (remaining route-map "A" "B")))
    (is (= 0 (remaining route-map "B" "C")))
    (is (<= customers @starts))))

(defn -main [& _]
  (let [{:keys [fail error]} (try
                              (run-tests 'task-c6-test)
                              (finally (shutdown-agents)))]
    (when (pos? (+ fail error))
      (System/exit 1))))
