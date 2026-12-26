import React from 'react'
import BlurCircle from './BlurCircle'
import { ChevronLeftIcon } from 'lucide-react'
import { ChevronRightIcon } from 'lucide-react'
import { useState } from 'react'
import toast from 'react-hot-toast'
import { useNavigate } from 'react-router-dom'

const DateSelect = ({dateTime,id}) => {

    const navigate= useNavigate();

    const [selectedDate, setSelectedDate] = useState(null);
    const onBookHandler = () => {
        if (!selectedDate) {
            return toast.error("Please select a date to proceed with booking.");
        } 
        navigate(`/movies/${id}/${selectedDate}`);
        scrollTo(0,0);
        
    };

  return (
    <div id="dateselect" className='pt-30'>
        <div className='flex flex-col md:flex-row items-center justify-between gap-10 
        relative p-8 bg-blue/10 border border-blue-300/20 rounded-lg'>
            <BlurCircle top='-100px' left='-100px' />
            <BlurCircle top='-100px' right='0px' />
            <div>
                <p className='text-lg font-semibold'>Choose Date</p>
                <div className='flex items-center gap-6 mt-5 text-sm'>
                    <ChevronLeftIcon width={28} />
                    <span className='grid grid-cols-3 md:flex flex-wrap md-max-w-lg gap-4'>
                        {Object.keys(dateTime).map((date) => {
                            const parsed = /^\d{4}-\d{2}-\d{2}$/.test(date)
                                ? new Date(`${date}T00:00:00Z`)
                                : new Date(date);
                            const dayNumber = Number.isNaN(parsed.getTime())
                                ? date
                                : parsed.getUTCDate();
                            const monthLabel = Number.isNaN(parsed.getTime())
                                ? ""
                                : parsed.toLocaleDateString("en-IN", {
                                    month: "short",
                                    timeZone: "UTC",
                                });
                            return (
                            <button onClick={() => setSelectedDate(date)} key={date} 
                            className={`flex flex-col items-center justify-center 
                            h-14 w-14 aspect-square rounded cursor-pointer
                            ${selectedDate === date ? 'bg-blue-500 text-white' : 'border border-blue-300/20'}`}>
                                <span className='text-lg font-semibold'>{dayNumber}</span>
                                <span className='text-lg font-semibold'>
                                    {monthLabel}</span>
                            </button>
                            );
                        })}
                    </span>
                    <ChevronRightIcon width={28} />
                </div>
            </div>
            <button onClick={onBookHandler} className=' bg-gradient-to-r from-blue-600 to-cyan-400 
                hover:from-blue-800 hover:to-cyan-600 text-white py-2 px-8 rounded
              transition-all cursor-pointer font-semibold'>
                Book Now
            </button>

        </div>
      
    </div>
  )
}
export default DateSelect
